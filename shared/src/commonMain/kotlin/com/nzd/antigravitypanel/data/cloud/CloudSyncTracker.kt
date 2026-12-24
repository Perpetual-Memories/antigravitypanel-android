package com.nzd.antigravitypanel.data.cloud

import com.nzd.antigravitypanel.data.credential.SavedAccount
import com.nzd.antigravitypanel.data.store.KeyValueStore
import com.nzd.antigravitypanel.data.store.StoreKey
import com.nzd.antigravitypanel.util.currentEpochSeconds
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** 元数据专用 JSON（比快照更宽松一点：手工修过的 / 未来加字段都能读）。 */
private val TrackerJson: Json = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
    encodeDefaults = true
}

/** 一次远端合并应用到本地后的结果。 */
data class CloudApplyOutcome(
    /** 本地存储里真的有键被改写 / 删除（需要界面重载）。 */
    val changed: Boolean,
    /** 账号表 / 凭证有变化（会话必须重新读）。 */
    val accountsChanged: Boolean,
)

/**
 * 包在 [KeyValueStore] 外层的同步追踪装饰器。
 *
 * 所有业务写入仍然走原来的接口，不用改各个设置类；写进来的可同步键会被记一笔
 * `(t, 来源设备, 值)` 到 [StoreKey.CLOUD_SYNC_META]。缓存、设备级键、云同步配置键
 * 不在白名单里，直接放行不记。
 *
 * `accounts_v1` 是单键数组，但同步层按 openid 拆成条目 + 墓碑：
 * 整表 LWW 会让 A 新增的账号被 B 的旧表盖掉、A 删掉的账号被 B 复活。
 */
class CloudSyncTracker(
    private val base: KeyValueStore,
    private val clock: () -> Long = ::currentEpochSeconds,
) : KeyValueStore {

    private val mutex = Mutex()
    private var metaCache: SyncMeta? = null
    private var deviceIdCache: String? = null

    override suspend fun read(key: String): String? = base.read(key)

    override fun peek(key: String): String? = base.peek(key)

    override suspend fun remove(key: String) {
        if (!CloudSyncRules.isTrackedKey(key)) {
            base.remove(key)
            return
        }
        // 写入与元数据更新放在同一把锁里：避免与远端合并「重建账号表」交错，
        // 导致刚写进去的本地变更被随后落盘的远端旧表覆盖。
        mutex.withLock {
            base.remove(key)
            val meta = loadMetaLocked()
            val prev = meta.kv[key]?.t ?: 0L
            val entry = SyncEntry(t = maxOf(clock(), prev + 1), o = ensureDeviceIdLocked(), v = null)
            saveMetaLocked(meta.copy(kv = meta.kv + (key to entry)))
        }
    }

    override suspend fun write(key: String, value: String) {
        if (key == StoreKey.ACCOUNTS_V1) {
            mutex.withLock {
                base.write(key, value)
                recordAccountsLocked(value)
            }
            return
        }
        if (!CloudSyncRules.isTrackedKey(key)) {
            base.write(key, value)
            return
        }
        mutex.withLock {
            base.write(key, value)
            val meta = loadMetaLocked()
            val prev = meta.kv[key]?.t ?: 0L
            val entry = SyncEntry(t = maxOf(clock(), prev + 1), o = ensureDeviceIdLocked(), v = value)
            saveMetaLocked(meta.copy(kv = meta.kv + (key to entry)))
        }
    }

    // ---------------- 给同步层用的接口 ----------------

    suspend fun deviceId(): String = mutex.withLock { ensureDeviceIdLocked() }

    suspend fun currentMeta(): SyncMeta = mutex.withLock { loadMetaLocked() }

    /** 组装快照用：按「是否同步凭证」过滤后的本地条目。 */
    suspend fun localEntries(includeCredentials: Boolean): Pair<Map<String, SyncEntry>, Map<String, SyncEntry>> {
        val meta = currentMeta()
        val kv = if (includeCredentials) meta.kv else meta.kv.filterKeys { !CloudSyncRules.isCredentialKey(it) }
        val accounts = if (includeCredentials) meta.accounts else emptyMap()
        return kv to accounts
    }

    /**
     * 把远端聚合来的条目和本机当前元数据合并，并把赢家应用到 [base]。
     *
     * 关键：应用远端条目时**原样保留它的 `(t, o)`** 写回元数据；如果在这里重新打「现在」，
     * 同步来的旧值就会变成最新值，下一轮再弹回别的设备。
     */
    suspend fun mergeAndApply(
        remoteKv: Map<String, SyncEntry>,
        remoteAccounts: Map<String, SyncEntry>,
        includeCredentials: Boolean,
    ): CloudApplyOutcome = mutex.withLock {
        val meta = loadMetaLocked()
        var changed = false
        var accountsChanged = false

        val newKv = LinkedHashMap(meta.kv)
        for ((key, remote) in remoteKv) {
            if (!CloudSyncRules.isTrackedKey(key)) continue
            if (!includeCredentials && CloudSyncRules.isCredentialKey(key)) continue
            val local = newKv[key]
            val winner = CloudMerge.betterEntry(local, remote) ?: continue
            if (local != null && winner == local) continue
            if (winner != remote) continue
            applyKvToBase(key, winner)
            newKv[key] = winner
            changed = true
        }

        val newAccounts = LinkedHashMap(meta.accounts)
        if (includeCredentials) {
            for ((openid, remote) in remoteAccounts) {
                if (openid.isBlank()) continue
                val local = newAccounts[openid]
                val winner = CloudMerge.betterEntry(local, remote) ?: continue
                if (local != null && winner == local) continue
                if (winner != remote) continue
                newAccounts[openid] = winner
                accountsChanged = true
            }
            if (accountsChanged) {
                val rebuilt = rebuildAccountsTable(newAccounts)
                if (rebuilt != null) accountsChanged = true
                changed = true
            }
        }

        if (changed || accountsChanged) {
            saveMetaLocked(meta.copy(kv = newKv, accounts = newAccounts))
        }
        CloudApplyOutcome(changed = changed, accountsChanged = accountsChanged)
    }

    // ---------------- 内部实现 ----------------

    private suspend fun applyKvToBase(key: String, entry: SyncEntry) {
        val value = entry.v
        if (value == null) {
            base.remove(key)
        } else {
            base.write(key, value)
        }
    }

    /**
     * 用合并后的账号条目重建 `accounts_v1`。
     *
     * 先用 [base] 直写绕过追踪器（元数据里已经是 `(t, o)`，不能因为应用远端而再打新时间戳）；
     * 本机当前账号如果已被删 / 为空，按 `lastActiveSec` 最大的账号顶上。
     *
     * @return 是否有写回
     */
    private suspend fun rebuildAccountsTable(accounts: Map<String, SyncEntry>): Boolean? {
        val live = accounts.values
            .mapNotNull { it.v }
            .mapNotNull { raw -> runCatching { TrackerJson.decodeFromString(SavedAccount.serializer(), raw) }.getOrNull() }
            .distinctBy { it.openid }
            .sortedByDescending { it.lastActiveSec }
        val json = TrackerJson.encodeToString(live)
        val previous = base.read(StoreKey.ACCOUNTS_V1)
        if (previous != json) base.write(StoreKey.ACCOUNTS_V1, json)

        val activeId = base.read(StoreKey.ACTIVE_ACCOUNT_OPENID)?.takeIf { id -> live.any { it.openid == id } }
            ?: live.firstOrNull()?.openid
        if (activeId != null) {
            val active = live.first { it.openid == activeId }
            if (base.read(StoreKey.ACTIVE_ACCOUNT_OPENID) != activeId) {
                base.write(StoreKey.ACTIVE_ACCOUNT_OPENID, activeId)
            }
            if (base.read(StoreKey.COOKIE_RAW) != active.cookieRaw) {
                base.write(StoreKey.COOKIE_RAW, active.cookieRaw)
            }
        } else {
            // 远端把最后一个账号也删了：当前账号 / cookie 镜像一起清掉，别留旧凭证
            base.remove(StoreKey.ACTIVE_ACCOUNT_OPENID)
            base.remove(StoreKey.COOKIE_RAW)
        }
        return if (previous != json) true else null
    }

    private suspend fun recordAccountsLocked(newJson: String) {
        val meta = loadMetaLocked()
        val now = clock()
        val o = ensureDeviceIdLocked()
        val parsed = runCatching { TrackerJson.decodeFromString<List<SavedAccount>>(newJson) }.getOrNull() ?: return
        val newByOpenid = LinkedHashMap<String, String>()
        for (acc in parsed) {
            if (acc.openid.isNotBlank()) newByOpenid[acc.openid] = TrackerJson.encodeToString(acc)
        }
        val updated = LinkedHashMap(meta.accounts)
        var dirty = false
        for ((openid, json) in newByOpenid) {
            val old = meta.accounts[openid]
            if (old?.v == json) continue
            updated[openid] = SyncEntry(t = maxOf(now, (old?.t ?: 0L) + 1), o = o, v = json)
            dirty = true
        }
        for ((openid, old) in meta.accounts) {
            if (openid in newByOpenid) continue
            // 已经是墓碑的别每次写表都续时间
            if (old.v == null) continue
            updated[openid] = SyncEntry(t = maxOf(now, old.t + 1), o = o, v = null)
            dirty = true
        }
        if (dirty) saveMetaLocked(meta.copy(accounts = updated))
    }

    private suspend fun loadMetaLocked(): SyncMeta {
        metaCache?.let { return it }
        val raw = base.read(StoreKey.CLOUD_SYNC_META)
        val parsed = raw?.let { runCatching { TrackerJson.decodeFromString<SyncMeta>(it) }.getOrNull() }
        if (parsed != null) {
            metaCache = parsed
            return parsed
        }
        // 首次启用同步：把本机已有数据按当前时间登记一遍，避免"功能上线前写下的设置"在合并时被当成不存在
        val seeded = seedLocked()
        saveMetaLocked(seeded)
        return seeded
    }

    private suspend fun seedLocked(): SyncMeta {
        val now = clock()
        val o = ensureDeviceIdLocked()
        val kv = LinkedHashMap<String, SyncEntry>()
        for (key in CloudSyncRules.GLOBAL_KEYS) {
            val value = base.read(key) ?: continue
            kv[key] = SyncEntry(t = now, o = o, v = value)
        }
        val accounts = LinkedHashMap<String, SyncEntry>()
        val owners = LinkedHashSet<String>()
        for ((openid, json) in readSavedAccounts()) {
            accounts[openid] = SyncEntry(t = now, o = o, v = json)
            owners += openid
        }
        base.read(StoreKey.ACTIVE_ACCOUNT_OPENID)?.takeIf { it.isNotBlank() }?.let { owners += it }
        for (owner in owners) {
            for (key in CloudSyncRules.ACCOUNT_DATA_KEYS) {
                val resolved = CloudSyncRules.accountKey(owner, key)
                val value = base.read(resolved) ?: continue
                kv[resolved] = SyncEntry(t = now, o = o, v = value)
            }
            for (key in CloudSyncRules.ACCOUNT_CREDENTIAL_KEYS) {
                val resolved = CloudSyncRules.accountKey(owner, key)
                val value = base.read(resolved) ?: continue
                kv[resolved] = SyncEntry(t = now, o = o, v = value)
            }
        }
        return SyncMeta(kv = kv, accounts = accounts)
    }

    private suspend fun readSavedAccounts(): Map<String, String> {
        val raw = base.read(StoreKey.ACCOUNTS_V1) ?: return emptyMap()
        val parsed = runCatching { TrackerJson.decodeFromString<List<SavedAccount>>(raw) }.getOrNull() ?: return emptyMap()
        val map = LinkedHashMap<String, String>()
        for (acc in parsed) {
            if (acc.openid.isNotBlank()) map[acc.openid] = TrackerJson.encodeToString(acc)
        }
        return map
    }

    private suspend fun saveMetaLocked(meta: SyncMeta) {
        metaCache = meta
        base.write(StoreKey.CLOUD_SYNC_META, TrackerJson.encodeToString(meta))
    }

    private suspend fun ensureDeviceIdLocked(): String {
        deviceIdCache?.let { return it }
        val stored = base.read(StoreKey.CLOUD_DEVICE_ID)?.trim()
        if (stored != null && CloudSyncRules.isDeviceId(stored)) {
            deviceIdCache = stored
            return stored
        }
        val created = newCloudDeviceId()
        base.write(StoreKey.CLOUD_DEVICE_ID, created)
        deviceIdCache = created
        return created
    }
}

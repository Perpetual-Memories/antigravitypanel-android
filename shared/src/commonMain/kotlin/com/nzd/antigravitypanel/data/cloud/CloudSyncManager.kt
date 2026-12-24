package com.nzd.antigravitypanel.data.cloud

import com.nzd.antigravitypanel.data.backup.BackupMatch
import com.nzd.antigravitypanel.data.backup.BackupMatchDetail
import com.nzd.antigravitypanel.data.backup.toBackupDetail
import com.nzd.antigravitypanel.data.backup.toBackupMatch
import com.nzd.antigravitypanel.data.backup.toEntity
import com.nzd.antigravitypanel.data.db.MatchBossStatEntity
import com.nzd.antigravitypanel.data.db.MatchEntity
import com.nzd.antigravitypanel.data.settings.UserSettings
import com.nzd.antigravitypanel.data.store.KeyValueStore
import com.nzd.antigravitypanel.data.store.StoreKey
import com.nzd.antigravitypanel.data.webdav.CloudDav
import com.nzd.antigravitypanel.data.webdav.DavResource
import com.nzd.antigravitypanel.data.webdav.DavXml
import com.nzd.antigravitypanel.data.webdav.WebDavClient
import com.nzd.antigravitypanel.data.webdav.WebDavErrorKind
import com.nzd.antigravitypanel.data.webdav.WebDavException
import com.nzd.antigravitypanel.util.currentEpochSeconds
import com.nzd.antigravitypanel.util.minusCalendarMonths
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex

/**
 * 云同步编排：配置读写、连接测试、自动到期判断、一次完整的「拉取合并 → 全量上传 → 剪枝」。
 *
 * 远端布局（坚果云实测：目录只能建不能删，所以目录名固定可预测）：
 * ```
 * <服务器地址>/<远端目录>/<deviceId>/AntigravityPanel_<版本>_<yyyy-MMdd-HHmmss>.zip
 * ```
 * 每台设备只写自己的目录，每份快照都是**本机合并后的全量状态**，只保留最近 3 份。
 * 合并时只读各设备目录里最新的那一份（上一份全量快照），不需要分页、不依赖 MOVE / If-Match。
 */
class CloudSyncManager(
    private val base: KeyValueStore,
    private val tracker: CloudSyncTracker,
    private val matchStore: CloudMatchStore,
    private val detailStore: CloudDetailStore,
    private val appVersion: String,
    private val davFactory: (CloudSyncConfig) -> CloudDav = { WebDavClient(it.username, it.password) },
    private val nowSec: () -> Long = ::currentEpochSeconds,
) {
    private val syncMutex = Mutex()
    private val _state: MutableStateFlow<CloudSyncState>
    val state: StateFlow<CloudSyncState>

    init {
        _state = MutableStateFlow(
            CloudSyncState(
                config = readConfig(),
                lastSyncAtSec = peek(StoreKey.CLOUD_LAST_SYNC_AT)?.toLongOrNull() ?: 0L,
                lastMatchCount = peek(StoreKey.CLOUD_LAST_MATCH_COUNT)?.toIntOrNull() ?: 0,
                lastDetailCount = peek(StoreKey.CLOUD_LAST_DETAIL_COUNT)?.toIntOrNull() ?: 0,
                lastError = peek(StoreKey.CLOUD_LAST_ERROR).orEmpty(),
            ),
        )
        state = _state.asStateFlow()
    }

    // ---------------- 配置 ----------------

    suspend fun setEnabled(enabled: Boolean) {
        val previous = _state.value.config
        if (previous.enabled == enabled) return
        mutateConfig({ it.copy(enabled = enabled) }, resetFailure = enabled)
    }

    suspend fun setFreqDays(days: Int) {
        val value = days.takeIf { it in CloudSyncRules.FREQ_OPTIONS } ?: CloudSyncRules.DEFAULT_FREQ_DAYS
        if (_state.value.config.freqDays == value) return
        mutateConfig({ it.copy(freqDays = value) })
    }

    suspend fun setWifiOnly(value: Boolean) {
        if (_state.value.config.wifiOnly == value) return
        mutateConfig({ it.copy(wifiOnly = value) })
    }

    /** 「保留最近同步份数」：3/5/…/50，0 = 全部保留（不删旧文件）。 */
    suspend fun setKeepSnapshots(count: Int) {
        val value = count.takeIf { it in CloudSyncRules.KEEP_SNAPSHOTS_OPTIONS }
            ?: CloudSyncRules.DEFAULT_KEEP_SNAPSHOTS
        if (_state.value.config.keepSnapshots == value) return
        mutateConfig({ it.copy(keepSnapshots = value) })
    }

    suspend fun setSyncCredentials(value: Boolean) {
        if (_state.value.config.syncCredentials == value) return
        mutateConfig({ it.copy(syncCredentials = value) })
    }

    /**
     * 保存连接字段（服务器地址 / 账号 / 应用密码 / 远端目录）。
     * 校验不过不落盘，直接返回中文提示；成功返回 null（并把失败退避清零，方便立刻重试）。
     */
    suspend fun saveConnection(
        url: String,
        username: String,
        password: String,
        remoteDir: String,
    ): String? {
        val normalizedUrl = url.trim()
        val normalizedUser = username.trim()
        val normalizedDir = CloudSyncRules.normalizeRemoteDir(remoteDir)
        val invalid: String? = CloudSyncRules.validateServerUrl(normalizedUrl)
            ?: CloudSyncRules.validateRemoteDir(remoteDir)
            ?: when {
                normalizedUser.isEmpty() -> "请填写 WebDAV 账号"
                password.isEmpty() -> "请填写 WebDAV 应用密码"
                else -> null
            }
        if (invalid != null) {
            _state.update { it.copy(notice = "保存失败：$invalid", noticeIsError = true) }
            return invalid
        }
        val next = _state.value.config.copy(
            url = normalizedUrl,
            username = normalizedUser,
            password = password,
            remoteDir = normalizedDir,
        )
        mutateConfig({ next }, resetFailure = true)
        _state.update { it.copy(notice = "连接配置已保存", noticeIsError = false) }
        return null
    }

    private suspend fun mutateConfig(
        transform: (CloudSyncConfig) -> CloudSyncConfig,
        resetFailure: Boolean = false,
    ) {
        val next = transform(_state.value.config)
        persistConfig(next)
        if (resetFailure) clearFailureState()
        _state.update { state ->
            state.copy(
                config = next,
                lastError = if (resetFailure) "" else state.lastError,
                notice = if (resetFailure) "" else state.notice,
                noticeIsError = if (resetFailure) false else state.noticeIsError,
            )
        }
    }

    private suspend fun persistConfig(cfg: CloudSyncConfig) {
        base.write(StoreKey.CLOUD_ENABLED, if (cfg.enabled) "1" else "0")
        base.write(StoreKey.CLOUD_URL, cfg.url.trim())
        base.write(StoreKey.CLOUD_USER, cfg.username.trim())
        base.write(StoreKey.CLOUD_PASS, cfg.password)
        base.write(StoreKey.CLOUD_REMOTE_DIR, cfg.remoteDir.trim())
        base.write(StoreKey.CLOUD_FREQ_DAYS, cfg.freqDays.toString())
        base.write(StoreKey.CLOUD_KEEP_SNAPSHOTS, cfg.keepSnapshots.toString())
        base.write(StoreKey.CLOUD_WIFI_ONLY, if (cfg.wifiOnly) "1" else "0")
        base.write(StoreKey.CLOUD_SYNC_CREDENTIALS, if (cfg.syncCredentials) "1" else "0")
    }

    private suspend fun clearFailureState() {
        base.write(StoreKey.CLOUD_FAIL_COUNT, "0")
        base.write(StoreKey.CLOUD_NEXT_RETRY_AT, "0")
        base.write(StoreKey.CLOUD_LAST_ERROR, "")
    }

    private fun readConfig(): CloudSyncConfig {
        val defaults = CloudSyncConfig()
        val url = peek(StoreKey.CLOUD_URL)?.takeIf { it.isNotBlank() } ?: defaults.url
        val dir = peek(StoreKey.CLOUD_REMOTE_DIR)?.takeIf { it.isNotBlank() } ?: defaults.remoteDir
        val freq = peek(StoreKey.CLOUD_FREQ_DAYS)?.toIntOrNull()?.takeIf { it in CloudSyncRules.FREQ_OPTIONS }
            ?: defaults.freqDays
        return CloudSyncConfig(
            enabled = peek(StoreKey.CLOUD_ENABLED) == "1",
            url = url,
            username = peek(StoreKey.CLOUD_USER).orEmpty(),
            password = peek(StoreKey.CLOUD_PASS).orEmpty(),
            remoteDir = dir,
            freqDays = freq,
            keepSnapshots = peek(StoreKey.CLOUD_KEEP_SNAPSHOTS)?.toIntOrNull()
                ?.takeIf { it in CloudSyncRules.KEEP_SNAPSHOTS_OPTIONS }
                ?: defaults.keepSnapshots,
            // 默认开：只有显式写过 "0" 才是关
            wifiOnly = peek(StoreKey.CLOUD_WIFI_ONLY) != "0",
            // 默认关：只有 "1" 才是开
            syncCredentials = peek(StoreKey.CLOUD_SYNC_CREDENTIALS) == "1",
        )
    }

    private fun peek(key: String): String? = runCatching { base.peek(key) }.getOrNull()

    // ---------------- 测试连接 ----------------

    suspend fun testConnection(url: String, username: String, password: String): CloudTestOutcome {
        CloudSyncRules.validateServerUrl(url)?.let { return CloudTestOutcome(false, it) }
        if (username.isBlank()) return CloudTestOutcome(false, "请填写 WebDAV 账号")
        if (password.isEmpty()) return CloudTestOutcome(false, "请填写 WebDAV 应用密码")
        _state.update { it.copy(testing = true, notice = "正在测试连接…", noticeIsError = false) }
        return try {
            val cfg = _state.value.config.copy(url = url.trim(), username = username.trim(), password = password)
            val dav = davFactory(cfg)
            dav.propfind(CloudSyncRules.joinDirUrl(CloudSyncRules.normalizeBaseUrl(cfg.url)), 0)
            _state.update { it.copy(testing = false, notice = "连接成功", noticeIsError = false) }
            CloudTestOutcome(true, "连接成功")
        } catch (e: CancellationException) {
            _state.update { it.copy(testing = false) }
            throw e
        } catch (e: Throwable) {
            val message = cloudErrorMessage(e)
            _state.update { it.copy(testing = false, notice = "连接失败：$message", noticeIsError = true) }
            CloudTestOutcome(false, message)
        }
    }

    // ---------------- 自动同步判断 ----------------

    /**
     * 进入 App（冷启动或从后台回前台）时调一次。
     *
     * 规则：开关打开 + 配置合法 +（仅 Wi-Fi 时要连 Wi-Fi）+ 没在退避期 +
     * 距上次成功同步满 [CloudSyncConfig.freqDays] 天（从未成功过＝立即全量上传）。
     */
    suspend fun autoSyncIfDue(isWifi: Boolean): CloudSyncResult {
        val cfg = _state.value.config
        if (!cfg.enabled) return CloudSyncResult(ran = false, skipReason = "disabled")
        val configError = cfg.validationError()
        if (configError != null) return CloudSyncResult(ran = false, skipReason = "not_configured", error = configError)
        if (_state.value.running) return CloudSyncResult(ran = false, skipReason = "busy")
        if (cfg.wifiOnly && !isWifi) {
            _state.update { it.copy(notice = "当前不是 Wi-Fi 网络，已跳过自动同步", noticeIsError = false) }
            return CloudSyncResult(ran = false, skipReason = "wifi")
        }
        val now = nowSec()
        val nextRetry = peek(StoreKey.CLOUD_NEXT_RETRY_AT)?.toLongOrNull() ?: 0L
        if (now < nextRetry) {
            return CloudSyncResult(ran = false, skipReason = "cooldown")
        }
        val last = _state.value.lastSyncAtSec
        val freqSec = cfg.freqDays.coerceAtLeast(1) * 86_400L
        if (last > 0L && now - last < freqSec) {
            return CloudSyncResult(ran = false, skipReason = "not_due")
        }
        return syncNow(manual = false)
    }

    // ---------------- 同步主流程 ----------------

    suspend fun syncNow(manual: Boolean): CloudSyncResult {
        if (!syncMutex.tryLock()) {
            return CloudSyncResult(ran = false, skipReason = "busy")
        }
        try {
            val cfg = _state.value.config
            val configError = cfg.validationError()
            if (configError != null) {
                _state.update { it.copy(notice = configError, noticeIsError = true) }
                return CloudSyncResult(ran = false, skipReason = "not_configured", error = configError)
            }
            val startedAt = nowSec()
            _state.update { it.copy(running = true, notice = "", noticeIsError = false) }

            val deviceId = tracker.deviceId()
            val baseUrl = CloudSyncRules.normalizeBaseUrl(cfg.url)
            val dirSegments = CloudSyncRules.remoteDirSegments(cfg.remoteDir)
            val remoteDirUrl = CloudSyncRules.joinUrl(baseUrl, *dirSegments.toTypedArray())
            val dav = davFactory(cfg)

            // 1) 读远端：各设备目录里最新的一份可读快照
            val remoteSnapshots = fetchRemoteSnapshots(dav, remoteDirUrl, deviceId)

            // 2) 聚合远端条目（每个键 / 账号取 LWW 赢家）
            val remoteKv = LinkedHashMap<String, SyncEntry>()
            val remoteAccounts = LinkedHashMap<String, SyncEntry>()
            val remoteOwners = LinkedHashSet<String>()
            for ((_, snapshot) in remoteSnapshots) {
                for ((key, entry) in snapshot.kv) {
                    remoteKv[key] = CloudMerge.betterEntry(remoteKv[key], entry) ?: entry
                }
                for ((openid, entry) in snapshot.accounts) {
                    remoteAccounts[openid] = CloudMerge.betterEntry(remoteAccounts[openid], entry) ?: entry
                }
                remoteOwners += snapshot.matches.keys
                remoteOwners += snapshot.details.keys
            }

            // 3) 合并到本机：KV + 账号表（凭证只在开关打开时）
            val applyOutcome = tracker.mergeAndApply(
                remoteKv = remoteKv,
                remoteAccounts = remoteAccounts,
                includeCredentials = cfg.syncCredentials,
            )

            // 4) 合并对局 / 详情（roomId 并集，完整优先；按本机保留期过滤）
            val retentionMonths = peek(StoreKey.RETENTION_MONTHS)?.toIntOrNull()
                ?: UserSettings.DEFAULT_RETENTION_MONTHS
            val cutoffSec = if (retentionMonths > 0) minusCalendarMonths(startedAt, retentionMonths) else null
            val matchChanged = applyRemoteMatches(remoteSnapshots, cutoffSec)

            // 5) 用合并后的本地状态打全量快照并上传
            val snapshot = buildLocalSnapshot(cfg, deviceId, startedAt, remoteOwners, cutoffSec)
            val bytes = CloudSnapshotCodec.encode(snapshot)

            ensureRemoteDirs(dav, baseUrl, dirSegments, deviceId)
            val fileName = CloudSyncRules.snapshotFileName(appVersion, startedAt)
            val uploadUrl = CloudSyncRules.joinUrl(remoteDirUrl, deviceId, fileName)
            dav.put(uploadUrl, bytes)

            // 6) 本设备目录按设置只留最近 N 份（0 = 全部保留不删；失败不影响本次同步结果）
            runCatching {
                pruneOwnSnapshots(dav, CloudSyncRules.joinDirUrl(remoteDirUrl, deviceId), cfg.keepSnapshots)
            }

            // 7) 记录成功（对局数 / 详情数落盘，供设置页「上次结果」合并显示）
            val finishedAt = nowSec()
            val matchCount = snapshot.matches.values.sumOf { it.size }
            val detailCount = snapshot.details.values.sumOf { it.size }
            base.write(StoreKey.CLOUD_LAST_SYNC_AT, finishedAt.toString())
            base.write(StoreKey.CLOUD_LAST_MATCH_COUNT, matchCount.toString())
            base.write(StoreKey.CLOUD_LAST_DETAIL_COUNT, detailCount.toString())
            base.write(StoreKey.CLOUD_LAST_ATTEMPT_AT, finishedAt.toString())
            base.write(StoreKey.CLOUD_FAIL_COUNT, "0")
            base.write(StoreKey.CLOUD_NEXT_RETRY_AT, "0")
            base.write(StoreKey.CLOUD_LAST_ERROR, "")
            _state.update {
                it.copy(
                    running = false,
                    lastSyncAtSec = finishedAt,
                    lastMatchCount = matchCount,
                    lastDetailCount = detailCount,
                    lastError = "",
                    // 同步完成的结果不再单占一条提示，统一并进「上次结果」行
                    notice = "",
                    noticeIsError = false,
                )
            }
            return CloudSyncResult(
                ran = true,
                success = true,
                applied = applyOutcome.changed || matchChanged,
                uploaded = true,
                matchCount = matchCount,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            val message = cloudErrorMessage(e)
            val failedAt = nowSec()
            val failCount = (peek(StoreKey.CLOUD_FAIL_COUNT)?.toIntOrNull() ?: 0) + 1
            val retryAt = failedAt + retryDelaySec(failCount)
            runCatching {
                base.write(StoreKey.CLOUD_LAST_ATTEMPT_AT, failedAt.toString())
                base.write(StoreKey.CLOUD_FAIL_COUNT, failCount.toString())
                base.write(StoreKey.CLOUD_NEXT_RETRY_AT, retryAt.toString())
                base.write(StoreKey.CLOUD_LAST_ERROR, message)
            }
            _state.update {
                it.copy(
                    running = false,
                    lastError = message,
                    // 失败原因已在「上次结果」行里显示（失败：…），不再重复挂一条提示
                    notice = "",
                    noticeIsError = false,
                )
            }
            return CloudSyncResult(ran = true, success = false, error = message)
        } finally {
            syncMutex.unlock()
            if (_state.value.running) _state.update { it.copy(running = false) }
        }
    }

    // ---------------- 远端读取 ----------------

    /**
     * 列出 `<远端目录>/<deviceId>/` 下的快照，每台其他设备取最新的一份能解开的。
     * 目录不存在（404 / 409）当作远端还没有数据。读文件期间被删（GET 404）就试下一份。
     */
    private suspend fun fetchRemoteSnapshots(
        dav: CloudDav,
        remoteDirUrl: String,
        ownDeviceId: String,
    ): List<Pair<String, CloudSnapshot>> {
        val entries = try {
            dav.propfind(CloudSyncRules.joinDirUrl(remoteDirUrl), 1)
        } catch (e: WebDavException) {
            if (e.kind == WebDavErrorKind.NotFound || e.kind == WebDavErrorKind.Conflict) return emptyList()
            throw e
        }
        val deviceIds = entries
            .filter { it.isCollection }
            .mapNotNull { DavXml.lastSegment(it.href) }
            .filter { CloudSyncRules.isDeviceId(it) && it != ownDeviceId }
            .distinct()
            .sorted()
        val result = ArrayList<Pair<String, CloudSnapshot>>()
        for (devId in deviceIds) {
            val deviceDirUrl = CloudSyncRules.joinDirUrl(remoteDirUrl, devId)
            val files = try {
                dav.propfind(deviceDirUrl, 1)
            } catch (e: WebDavException) {
                if (e.kind == WebDavErrorKind.NotFound) continue
                throw e
            }
            val candidates = files
                .filter { !it.isCollection }
                .mapNotNull { res ->
                    val name = DavXml.lastSegment(res.href) ?: return@mapNotNull null
                    val sortKey = CloudSyncRules.snapshotSortKey(name) ?: return@mapNotNull null
                    name to sortKey
                }
                .distinctBy { it.first }
                .sortedByDescending { it.second }
            var decoded: CloudSnapshot? = null
            var lastError: CloudSnapshotException? = null
            for ((name, _) in candidates) {
                val bytes = dav.get(CloudSyncRules.joinUrl(deviceDirUrl, name)) ?: continue
                try {
                    val snapshot = CloudSnapshotCodec.decode(bytes)
                    if (snapshot.deviceId != devId) {
                        throw CloudSnapshotException("快照与所在设备目录不一致")
                    }
                    decoded = snapshot
                    break
                } catch (e: CloudSnapshotException) {
                    lastError = e
                }
            }
            if (decoded != null) {
                result += devId to decoded
            } else if (lastError != null) {
                throw WebDavException(
                    WebDavErrorKind.Parse,
                    message = "远端设备 ${devId.take(8)}… 的快照无法读取：${lastError.message ?: "格式不正确"}",
                )
            }
        }
        return result
    }

    // ---------------- 本机快照 ----------------

    private suspend fun buildLocalSnapshot(
        cfg: CloudSyncConfig,
        deviceId: String,
        now: Long,
        extraOwners: Set<String>,
        cutoffSec: Long?,
    ): CloudSnapshot {
        val meta = tracker.currentMeta()
        val kv = if (cfg.syncCredentials) {
            meta.kv
        } else {
            meta.kv.filterKeys { !CloudSyncRules.isCredentialKey(it) }
        }
        val accounts = if (cfg.syncCredentials) meta.accounts else emptyMap()

        val owners = LinkedHashSet<String>()
        owners += meta.accounts.filterValues { it.v != null }.keys
        owners += extraOwners

        val matches = LinkedHashMap<String, List<BackupMatch>>()
        val details = LinkedHashMap<String, List<BackupMatchDetail>>()
        for (owner in owners) {
            if (owner.isBlank()) continue
            // 快照只含本机保留期内的对局：设备 A 裁掉的老记录不会被它重新传回云端，
            // 也不会因为别的设备还有就每轮拉回来。详情只跟仍然保留的对局一起上传。
            val ms = matchStore.all(owner)
                .map { it.toBackupMatch() }
                .filter { cutoffSec == null || it.eventTimeSec <= 0L || it.eventTimeSec >= cutoffSec }
                .sortedBy { it.roomId }
            if (ms.isNotEmpty()) matches[owner] = ms
            val keptRooms = ms.mapTo(HashSet()) { it.roomId }
            val ds = detailStore.all(owner)
                .map { it.toBackupDetail() }
                .filter { it.roomId in keptRooms }
                .sortedBy { it.roomId }
            if (ds.isNotEmpty()) details[owner] = ds
        }
        return CloudSnapshot(
            deviceId = deviceId,
            appVersion = appVersion,
            createdAtSec = now,
            kv = kv,
            accounts = accounts,
            matches = matches,
            details = details,
        )
    }

    // ---------------- 对局 / 详情的合并落库 ----------------

    /**
     * 把远端快照里的对局 / 详情并入本机 Room。
     *
     * - 对局按 roomId 并集，「更完整」的赢（[CloudMerge.betterMatch]）；只有赢家不同于本机时才写。
     * - 早于本机保留期的远端记录**不写入**：保留期是本地策略，不能把设备 A 裁掉的老记录
     *   每轮又拉回来。
     * - 详情只写到「本地已有或本轮已写入的对局」上，避免产生无主详情行。
     *
     * @return 是否真的写入了任何行
     */
    private suspend fun applyRemoteMatches(
        snapshots: List<Pair<String, CloudSnapshot>>,
        cutoffSec: Long?,
    ): Boolean {
        if (snapshots.isEmpty()) return false
        val remoteMatches = LinkedHashMap<String, List<BackupMatch>>()
        val remoteDetails = LinkedHashMap<String, List<BackupMatchDetail>>()
        for ((_, snapshot) in snapshots) {
            for ((owner, list) in snapshot.matches) {
                if (owner.isBlank()) continue
                remoteMatches[owner] = CloudMerge.mergeMatchLists(remoteMatches[owner].orEmpty(), list)
            }
            for ((owner, list) in snapshot.details) {
                if (owner.isBlank()) continue
                remoteDetails[owner] = CloudMerge.mergeDetailLists(remoteDetails[owner].orEmpty(), list)
            }
        }
        val owners = LinkedHashSet<String>()
        owners += remoteMatches.keys
        owners += remoteDetails.keys
        var changed = false

        for (owner in owners) {
            val localRows = matchStore.all(owner)
            val localByRoom = localRows.associateBy { it.roomId }
            val toWrite = ArrayList<MatchEntity>()
            val allowedRooms = HashSet<String>()

            for (remote in remoteMatches[owner].orEmpty()) {
                if (remote.roomId.isBlank()) continue
                val local = localByRoom[remote.roomId]
                val winner = if (local == null) remote else CloudMerge.betterMatch(local.toBackupMatch(), remote)
                val entity = winner.toEntity(owner)
                if (cutoffSec != null && entity.eventTimeSec > 0L && entity.eventTimeSec < cutoffSec) continue
                allowedRooms += entity.roomId
                if (local == null || entity != local) {
                    toWrite += entity
                    changed = true
                }
            }
            for (row in localRows) {
                if (cutoffSec == null || row.eventTimeSec <= 0L || row.eventTimeSec >= cutoffSec) {
                    allowedRooms += row.roomId
                }
            }

            val detailWrites = ArrayList<MatchBossStatEntity>()
            val localDetails = detailStore.all(owner).associateBy { it.roomId }
            for (remote in remoteDetails[owner].orEmpty()) {
                if (remote.roomId.isBlank() || remote.roomId !in allowedRooms) continue
                val local = localDetails[remote.roomId]
                val winner = if (local == null) remote else CloudMerge.betterDetail(local.toBackupDetail(), remote)
                val entity = winner.toEntity(owner)
                if (local == null || entity != local) {
                    detailWrites += entity
                    changed = true
                }
            }

            for (chunk in toWrite.chunked(UPSERT_CHUNK_SIZE)) matchStore.upsertAll(chunk)
            for (chunk in detailWrites.chunked(UPSERT_CHUNK_SIZE)) detailStore.upsertAll(chunk)
        }
        return changed
    }

    // ---------------- 目录 / 上传剪枝 ----------------

    private suspend fun ensureRemoteDirs(
        dav: CloudDav,
        baseUrl: String,
        dirSegments: List<String>,
        deviceId: String,
    ) {
        var current = baseUrl
        for (segment in dirSegments) {
            current = CloudSyncRules.joinUrl(current, segment)
            try {
                dav.mkcol("$current/")
            } catch (e: WebDavException) {
                // 标准 WebDAV 已存在返回 405；坚果云实测已存在也返回 201；两种都算成功。
                if (e.kind == WebDavErrorKind.MethodNotAllowed) continue
                throw e
            }
        }
        try {
            dav.mkcol(CloudSyncRules.joinDirUrl(current, deviceId))
        } catch (e: WebDavException) {
            if (e.kind != WebDavErrorKind.MethodNotAllowed) throw e
        }
    }

    private suspend fun pruneOwnSnapshots(dav: CloudDav, ownDirUrl: String, keep: Int) {
        // 全部保留（0）时连列目录都省了，一个旧文件都不删
        if (keep <= 0) return
        val files = dav.propfind(ownDirUrl, 1)
        val snapshots = files
            .filter { !it.isCollection }
            .mapNotNull { res ->
                val name = DavXml.lastSegment(res.href) ?: return@mapNotNull null
                val sortKey = CloudSyncRules.snapshotSortKey(name) ?: return@mapNotNull null
                name to sortKey
            }
            .distinctBy { it.first }
            .sortedByDescending { it.second }
        for ((name, _) in snapshots.drop(keep)) {
            runCatching { dav.delete(CloudSyncRules.joinUrl(ownDirUrl, name)) }
        }
    }

    // ---------------- 错误文案 ----------------

    private fun cloudErrorMessage(e: Throwable): String = when (e) {
        is WebDavException -> e.message?.takeIf { it.isNotBlank() } ?: "WebDAV 请求失败"
        is CloudSnapshotException -> e.message ?: "远端快照格式不正确"
        else -> e.message?.takeIf { it.isNotBlank() }?.take(160) ?: "未知错误"
    }

    /** 自动重试退避：10 分钟起步，每失败一次翻倍，封顶 6 小时。 */
    private fun retryDelaySec(failCount: Int): Long {
        val shift = (failCount - 1).coerceIn(0, 6)
        return (600L shl shift).coerceAtMost(21_600L)
    }

    private companion object {
        const val UPSERT_CHUNK_SIZE = 500
    }
}

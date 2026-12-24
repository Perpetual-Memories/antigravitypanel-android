package com.nzd.antigravitypanel

import com.nzd.antigravitypanel.data.backup.BackupMatch
import com.nzd.antigravitypanel.data.backup.BackupMatchDetail
import com.nzd.antigravitypanel.data.backup.toEntity
import com.nzd.antigravitypanel.data.cloud.CloudDetailStore
import com.nzd.antigravitypanel.data.cloud.CloudMatchStore
import com.nzd.antigravitypanel.data.cloud.CloudSnapshot
import com.nzd.antigravitypanel.data.cloud.CloudSnapshotCodec
import com.nzd.antigravitypanel.data.cloud.CloudSyncJson
import com.nzd.antigravitypanel.data.cloud.CloudSyncManager
import com.nzd.antigravitypanel.data.cloud.CloudSyncTracker
import com.nzd.antigravitypanel.data.cloud.SyncEntry
import com.nzd.antigravitypanel.data.credential.SavedAccount
import com.nzd.antigravitypanel.data.db.MatchBossStatEntity
import com.nzd.antigravitypanel.data.db.MatchEntity
import com.nzd.antigravitypanel.data.store.KeyValueStore
import com.nzd.antigravitypanel.data.store.StoreKey
import com.nzd.antigravitypanel.data.webdav.CloudDav
import com.nzd.antigravitypanel.data.webdav.DavResource
import com.nzd.antigravitypanel.data.webdav.DavXml
import com.nzd.antigravitypanel.data.webdav.WebDavErrorKind
import com.nzd.antigravitypanel.data.webdav.WebDavException
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val EPOCH = 1797941885L // 2026-12-22 20:18:05 +08:00
private const val BASE = "https://dav.example.com/dav"
private const val DIR = "AntigravityPanel"
private const val OWNER = "owner-a"

private class ManagerStore(initial: Map<String, String> = emptyMap()) : KeyValueStore {
    val map: LinkedHashMap<String, String> = LinkedHashMap(initial)
    override suspend fun read(key: String): String? = map[key]
    override suspend fun write(key: String, value: String) {
        map[key] = value
    }

    override suspend fun remove(key: String) {
        map.remove(key)
    }

    override fun peek(key: String): String? = map[key]
}

private class FakeDav : CloudDav {
    val dirs = sortedSetOf("$BASE/")
    val files = LinkedHashMap<String, ByteArray>()
    val calls = ArrayList<String>()
    var failPropfind: WebDavException? = null
    var failPut: WebDavException? = null
    var putCount = 0

    override suspend fun propfind(url: String, depth: Int): List<DavResource> {
        calls += "PROPFIND $depth $url"
        failPropfind?.let { throw it }
        if (url !in dirs) throw WebDavException(WebDavErrorKind.NotFound, 404, message = "远端路径不存在（HTTP 404）")
        val out = ArrayList<DavResource>()
        out += DavResource(href = url, isCollection = true)
        if (depth >= 1) {
            for (dir in dirs) {
                if (dir == url || !dir.startsWith(url)) continue
                val rest = dir.removePrefix(url).trimEnd('/')
                if (rest.isNotEmpty() && !rest.contains('/')) {
                    out += DavResource(href = dir, isCollection = true)
                }
            }
            for (path in files.keys) {
                if (!path.startsWith(url)) continue
                val rest = path.removePrefix(url)
                if (rest.isNotEmpty() && !rest.contains('/')) {
                    out += DavResource(href = path, isCollection = false, etag = "etag-${files.getValue(path).size}")
                }
            }
        }
        return out
    }

    override suspend fun mkcol(url: String) {
        calls += "MKCOL $url"
        if (!url.endsWith("/")) throw WebDavException(WebDavErrorKind.Conflict, 409, message = "目录地址需要以 / 结尾")
        if (url in dirs) return // 坚果云实测：已存在也返回成功
        val parent = url.trimEnd('/').substringBeforeLast('/') + "/"
        if (parent !in dirs) throw WebDavException(WebDavErrorKind.Conflict, 409, message = "上级目录不存在（HTTP 409）")
        dirs += url
    }

    override suspend fun get(url: String): ByteArray? {
        calls += "GET $url"
        return files[url]?.copyOf()
    }

    override suspend fun put(url: String, bytes: ByteArray) {
        calls += "PUT $url"
        failPut?.let { throw it }
        putCount++
        val parent = url.substringBeforeLast('/') + "/"
        if (parent !in dirs) throw WebDavException(WebDavErrorKind.Conflict, 409, message = "上级目录不存在（HTTP 409）")
        files[url] = bytes.copyOf()
    }

    override suspend fun delete(url: String) {
        calls += "DELETE $url"
        files.remove(url)
    }

    fun ownDir(deviceId: String): String = "$BASE/$DIR/$deviceId/"

    fun ownSnapshotNames(deviceId: String): List<String> {
        val prefix = ownDir(deviceId)
        return files.keys
            .filter { it.startsWith(prefix) && !it.removePrefix(prefix).contains('/') }
            .mapNotNull { DavXml.lastSegment(it) }
            .sorted()
    }

    fun snapshot(url: String): CloudSnapshot = CloudSnapshotCodec.decode(files.getValue(url))
}

private class FakeMatchStore : CloudMatchStore {
    val byOwner = LinkedHashMap<String, LinkedHashMap<String, MatchEntity>>()
    override suspend fun all(ownerOpenId: String): List<MatchEntity> =
        byOwner[ownerOpenId]?.values?.toList().orEmpty()

    override suspend fun upsertAll(rows: List<MatchEntity>) {
        for (row in rows) byOwner.getOrPut(row.ownerOpenId) { LinkedHashMap() }[row.roomId] = row
    }

    fun put(entity: MatchEntity) {
        byOwner.getOrPut(entity.ownerOpenId) { LinkedHashMap() }[entity.roomId] = entity
    }
}

private class FakeDetailStore : CloudDetailStore {
    val byOwner = LinkedHashMap<String, LinkedHashMap<String, MatchBossStatEntity>>()
    override suspend fun all(ownerOpenId: String): List<MatchBossStatEntity> =
        byOwner[ownerOpenId]?.values?.toList().orEmpty()

    override suspend fun upsertAll(rows: List<MatchBossStatEntity>) {
        for (row in rows) byOwner.getOrPut(row.ownerOpenId) { LinkedHashMap() }[row.roomId] = row
    }

    fun put(entity: MatchBossStatEntity) {
        byOwner.getOrPut(entity.ownerOpenId) { LinkedHashMap() }[entity.roomId] = entity
    }
}

private class ClockBox(var now: Long)

private class Device(
    val clock: ClockBox,
    val store: ManagerStore,
    val tracker: CloudSyncTracker,
    val matches: FakeMatchStore,
    val details: FakeDetailStore,
    val manager: CloudSyncManager,
) {
    suspend fun configure(syncCredentials: Boolean = false) {
        assertNull(manager.saveConnection("$BASE/", "user@example.com", "app-pass", DIR))
        manager.setEnabled(true)
        manager.setSyncCredentials(syncCredentials)
    }
}

private fun makeDevice(
    dav: FakeDav,
    initial: Map<String, String> = emptyMap(),
    now: Long = EPOCH,
): Device {
    val clock = ClockBox(now)
    val store = ManagerStore(initial)
    val tracker = CloudSyncTracker(store) { clock.now }
    val matches = FakeMatchStore()
    val details = FakeDetailStore()
    val manager = CloudSyncManager(
        base = store,
        tracker = tracker,
        matchStore = matches,
        detailStore = details,
        appVersion = "0.2.6",
        davFactory = { dav },
        nowSec = { clock.now },
    )
    return Device(clock, store, tracker, matches, details, manager)
}

private fun accountJson(openid: String = OWNER, cookie: String = "cookie-a", lastActiveSec: Long = 100L): String =
    CloudSyncJson.encodeToString(SavedAccount(openid = openid, cookieRaw = cookie, lastActiveSec = lastActiveSec))

private fun deviceAInitial(): Map<String, String> = mapOf(
    "theme_key_color" to "-7",
    StoreKey.ACCOUNTS_V1 to "[${accountJson()}]",
    StoreKey.ACTIVE_ACCOUNT_OPENID to OWNER,
    "account:v1:$OWNER:build_plan" to "plan-a",
    "account:v1:$OWNER:qq_cookie_raw" to "qq-a",
)

private fun match(
    roomId: String = "room-1",
    finished: Boolean = true,
    finTime: Int = 200,
    score: Long = 1234L,
    syncedAtSec: Long = 50L,
): BackupMatch = BackupMatch(
    roomId = roomId,
    openId = "v-open-id",
    eventTime = "2026-12-01 10:00:00",
    eventTimeSec = 1796000000L, // 早于当前 2026-12-22，但在默认 6 个月保留期内
    startTime = "2026-12-01 09:50:00",
    areaId = "1",
    finTime = finTime,
    duration = 600,
    isWin = true,
    gameMode = 1,
    modeType = 1,
    subModeType = 6,
    mapId = 17,
    score = score,
    seasonId = "7",
    kills = 20,
    deaths = 2,
    assists = 4,
    rank = 1,
    finished = finished,
    syncedAtSec = syncedAtSec,
)

private fun detail(roomId: String = "room-1", payload: String? = "{\"playerCount\":4}"): BackupMatchDetail =
    BackupMatchDetail(
        roomId = roomId,
        selfBossDamage = 500L,
        teamBossDamage = 800L,
        rivalBossDamage = 300L,
        updatedAtSec = 30L,
        payloadJson = payload,
    )

class CloudSyncManagerTest {

    @Test
    fun firstSyncUploadsFullSnapshotWithRequiredName() = runBlocking {
        val dav = FakeDav()
        val device = makeDevice(dav, deviceAInitial())
        device.matches.put(match().toEntity(OWNER))
        device.details.put(detail().toEntity(OWNER))
        device.configure(syncCredentials = false)

        val result = device.manager.autoSyncIfDue(isWifi = true)
        assertTrue(result.ran)
        assertTrue(result.success)
        assertFalse(result.applied)
        assertTrue(result.uploaded)
        assertEquals(1, result.matchCount)

        val deviceId = device.tracker.deviceId()
        val expectedUrl = "$BASE/$DIR/$deviceId/AntigravityPanel_0.2.6_2026-1222-201805.zip"
        assertTrue(dav.files.containsKey(expectedUrl), "实际文件：${dav.files.keys}")
        assertTrue(dav.dirs.contains("$BASE/$DIR/"))
        assertTrue(dav.dirs.contains("$BASE/$DIR/$deviceId/"))

        val snapshot = dav.snapshot(expectedUrl)
        assertEquals(deviceId, snapshot.deviceId)
        assertEquals("0.2.6", snapshot.appVersion)
        assertEquals(EPOCH, snapshot.createdAtSec)
        assertEquals("-7", snapshot.kv.getValue("theme_key_color").v)
        assertEquals("plan-a", snapshot.kv.getValue("account:v1:$OWNER:build_plan").v)
        // 凭证同步默认关：凭证与账号表都不进快照
        assertFalse("account:v1:$OWNER:qq_cookie_raw" in snapshot.kv)
        assertTrue(snapshot.accounts.isEmpty())
        assertEquals(listOf("room-1"), snapshot.matches.getValue(OWNER).map { it.roomId })
        assertEquals("{\"playerCount\":4}", snapshot.details.getValue(OWNER).single().payloadJson)

        // 状态落盘
        assertEquals(EPOCH, device.manager.state.value.lastSyncAtSec)
        assertEquals(1, device.manager.state.value.lastMatchCount)
        assertEquals(1, device.manager.state.value.lastDetailCount)
        assertEquals("", device.manager.state.value.notice) // 成功结果并入「上次结果」行，不再单独挂提示
        assertEquals("", device.manager.state.value.lastError)
        assertEquals(EPOCH.toString(), device.store.map[StoreKey.CLOUD_LAST_SYNC_AT])
        assertEquals("1", device.store.map[StoreKey.CLOUD_LAST_MATCH_COUNT])
        assertEquals("1", device.store.map[StoreKey.CLOUD_LAST_DETAIL_COUNT])
        assertEquals("0", device.store.map[StoreKey.CLOUD_FAIL_COUNT])

        // 没到期：同日再进前台不重复上传
        val again = device.manager.autoSyncIfDue(isWifi = true)
        assertFalse(again.ran)
        assertEquals("not_due", again.skipReason)
        assertEquals(1, dav.putCount)
    }

    @Test
    fun secondDeviceMergesRemoteAndUploadsItsOwnSnapshot() = runBlocking {
        val dav = FakeDav()
        val a = makeDevice(dav, deviceAInitial())
        a.matches.put(match().toEntity(OWNER))
        a.details.put(detail().toEntity(OWNER))
        a.configure()
        assertTrue(a.manager.autoSyncIfDue(isWifi = true).success)

        val b = makeDevice(dav, now = EPOCH + 10)
        b.configure()
        val resultB = b.manager.autoSyncIfDue(isWifi = true)
        assertTrue(resultB.success)
        assertTrue(resultB.applied) // 远端设置 / 对局真的改写了本地
        assertFalse(resultB.uploaded.not())

        // 远端设置与对局合入 B
        assertEquals("-7", b.store.map["theme_key_color"])
        assertEquals("plan-a", b.store.map["account:v1:$OWNER:build_plan"])
        assertTrue(b.matches.byOwner.getValue(OWNER).containsKey("room-1"))
        assertTrue(b.details.byOwner.getValue(OWNER).containsKey("room-1"))

        val bFiles = dav.ownSnapshotNames(b.tracker.deviceId())
        assertEquals(1, bFiles.size)
        val bSnapshotUrl = dav.ownDir(b.tracker.deviceId()) + bFiles.single()
        val bSnapshot = dav.snapshot(bSnapshotUrl)
        assertEquals("room-1", bSnapshot.matches.getValue(OWNER).single().roomId)
        assertEquals("-7", bSnapshot.kv.getValue("theme_key_color").v)

        // A 再同步：B 的快照与 A 自己的条目一致，不该被改回旧值
        a.clock.now = EPOCH + 20
        val againA = a.manager.syncNow(manual = true)
        assertTrue(againA.success)
        assertFalse(againA.applied)
        assertEquals("-7", a.store.map["theme_key_color"])
        assertEquals(2, dav.ownSnapshotNames(a.tracker.deviceId()).size)
    }

    @Test
    fun credentialsAreUploadedAndAppliedOnlyWhenEnabled() = runBlocking {
        val dav = FakeDav()
        val a = makeDevice(dav, deviceAInitial())
        a.matches.put(match().toEntity(OWNER))
        a.configure(syncCredentials = true)
        assertTrue(a.manager.autoSyncIfDue(isWifi = true).success)

        val aId = a.tracker.deviceId()
        val aFile = dav.ownDir(aId) + dav.ownSnapshotNames(aId).single()
        val aSnapshot = dav.snapshot(aFile)
        assertNotNull(aSnapshot.accounts[OWNER]?.v)
        assertEquals("qq-a", aSnapshot.kv.getValue("account:v1:$OWNER:qq_cookie_raw").v)

        // 新设备打开凭证同步 → 拿到账号、当前账号与 QQ 凭证
        val b = makeDevice(dav, now = EPOCH + 5)
        b.configure(syncCredentials = true)
        val rb = b.manager.autoSyncIfDue(isWifi = true)
        assertTrue(rb.success)
        assertTrue(rb.applied)
        assertTrue(b.store.map.getValue(StoreKey.ACCOUNTS_V1).contains(OWNER))
        assertEquals(OWNER, b.store.map[StoreKey.ACTIVE_ACCOUNT_OPENID])
        assertEquals("cookie-a", b.store.map[StoreKey.COOKIE_RAW])
        assertEquals("qq-a", b.store.map["account:v1:$OWNER:qq_cookie_raw"])

        // 新设备关闭凭证同步 → 设置 / 对局能合并，但账号凭证绝不落地
        val c = makeDevice(dav, now = EPOCH + 6)
        c.configure(syncCredentials = false)
        val rc = c.manager.autoSyncIfDue(isWifi = true)
        assertTrue(rc.success)
        assertEquals("-7", c.store.map["theme_key_color"])
        assertTrue(c.matches.byOwner.getValue(OWNER).containsKey("room-1"))
        assertNull(c.store.map[StoreKey.ACCOUNTS_V1])
        assertNull(c.store.map[StoreKey.ACTIVE_ACCOUNT_OPENID])
        assertNull(c.store.map[StoreKey.COOKIE_RAW])
        assertNull(c.store.map["account:v1:$OWNER:qq_cookie_raw"])
    }

    @Test
    fun keepsOnlyThreeSnapshotsPerDevice() = runBlocking {
        val dav = FakeDav()
        val a = makeDevice(dav, deviceAInitial())
        a.configure()
        val deviceId = a.tracker.deviceId()

        repeat(4) { index ->
            a.clock.now = EPOCH + index
            val r = a.manager.syncNow(manual = true)
            assertTrue(r.success, "第 ${index + 1} 次同步失败：${r.error}")
        }
        val names = dav.ownSnapshotNames(deviceId)
        assertEquals(3, names.size)
        assertEquals(
            listOf(
                "AntigravityPanel_0.2.6_2026-1222-201806.zip",
                "AntigravityPanel_0.2.6_2026-1222-201807.zip",
                "AntigravityPanel_0.2.6_2026-1222-201808.zip",
            ),
            names,
        )
        assertFalse((dav.ownDir(deviceId) + "AntigravityPanel_0.2.6_2026-1222-201805.zip") in dav.files)
        assertEquals(1, dav.calls.count { it.startsWith("DELETE ") })
    }

    @Test
    fun respectsWifiSwitchFrequencyAndFailureBackoff() = runBlocking {
        val dav = FakeDav()
        val a = makeDevice(dav, deviceAInitial())
        a.configure() // 默认每 7 天、仅 Wi-Fi 开

        // 非 Wi-Fi：自动同步跳过，不建目录不发 PUT
        val wifiSkip = a.manager.autoSyncIfDue(isWifi = false)
        assertFalse(wifiSkip.ran)
        assertEquals("wifi", wifiSkip.skipReason)
        assertTrue(dav.files.isEmpty())
        assertTrue("当前不是 Wi-Fi 网络，已跳过自动同步" in a.manager.state.value.notice)

        val first = a.manager.autoSyncIfDue(isWifi = true)
        assertTrue(first.success)
        assertEquals(1, dav.putCount)

        // 第 6 天：还没到期
        a.clock.now = EPOCH + 6 * 86_400L
        val notDue = a.manager.autoSyncIfDue(isWifi = true)
        assertFalse(notDue.ran)
        assertEquals("not_due", notDue.skipReason)
        assertEquals(1, dav.putCount)

        // 第 7 天：到期的首次进入 → 再次全量上传
        a.clock.now = EPOCH + 7 * 86_400L
        val second = a.manager.autoSyncIfDue(isWifi = true)
        assertTrue(second.success)
        assertEquals(2, dav.putCount)

        // 第二次成功同步之后又过了一个周期才到期；此时 PUT 401 →
        // 记录错误、10 分钟退避，期间自动同步跳过
        dav.failPut = WebDavException(WebDavErrorKind.Unauthorized, 401, message = "账号或应用密码不正确（HTTP 401）")
        a.clock.now = EPOCH + 14 * 86_400L + 5
        val failed = a.manager.autoSyncIfDue(isWifi = true)
        assertTrue(failed.ran)
        assertFalse(failed.success)
        assertTrue("账号或应用密码不正确" in failed.error)
        assertTrue("账号或应用密码不正确" in a.manager.state.value.lastError)
        assertEquals("1", a.store.map[StoreKey.CLOUD_FAIL_COUNT])
        assertEquals((a.clock.now + 600).toString(), a.store.map[StoreKey.CLOUD_NEXT_RETRY_AT])

        val cooling = a.manager.autoSyncIfDue(isWifi = true)
        assertFalse(cooling.ran)
        assertEquals("cooldown", cooling.skipReason)

        // 退避结束后恢复
        dav.failPut = null
        a.clock.now += 600
        val recovered = a.manager.autoSyncIfDue(isWifi = true)
        assertTrue(recovered.success, "恢复同步失败：${recovered.error}")
        assertEquals("0", a.store.map[StoreKey.CLOUD_FAIL_COUNT])
        assertEquals("0", a.store.map[StoreKey.CLOUD_NEXT_RETRY_AT])
        assertEquals("", a.store.map[StoreKey.CLOUD_LAST_ERROR])
    }

    @Test
    fun testConnectionDoesNotWriteRemoteOrLocalConfig() = runBlocking {
        val dav = FakeDav()
        val a = makeDevice(dav, deviceAInitial())
        val ok = a.manager.testConnection("$BASE/", "user@example.com", "app-pass")
        assertTrue(ok.ok)
        assertEquals("连接成功", ok.message)
        assertEquals(1, dav.calls.size)
        assertTrue(dav.calls.single().startsWith("PROPFIND 0"))
        assertTrue(dav.files.isEmpty())

        dav.failPropfind = WebDavException(WebDavErrorKind.Unauthorized, 401, message = "账号或应用密码不正确（HTTP 401）")
        val bad = a.manager.testConnection("$BASE/", "user@example.com", "wrong")
        assertFalse(bad.ok)
        assertTrue("账号或应用密码不正确" in bad.message)
        assertTrue(a.manager.state.value.noticeIsError)

        // 校验不通过时不发请求
        dav.calls.clear()
        val invalid = a.manager.testConnection("http://example.com/dav", "u", "p")
        assertFalse(invalid.ok)
        assertTrue("https://" in invalid.message)
        assertTrue(dav.calls.isEmpty())

        // 保存失败不落盘
        val before = a.store.map[StoreKey.CLOUD_PASS]
        val saveError = a.manager.saveConnection("http://example.com/dav", "u", "p", DIR)
        assertNotNull(saveError)
        assertTrue(a.manager.state.value.noticeIsError)
        assertEquals(before, a.store.map[StoreKey.CLOUD_PASS])
    }

    @Test
    fun localFinishedMatchWinsOverRemoteUnfinishedAndRetentionFiltersOldRows() = runBlocking {
        val dav = FakeDav()
        // 远端设备：一条与本地冲突的未完成对局，外加一条本地没有的新对局
        val remote = makeDevice(dav, deviceAInitial(), now = EPOCH - 100)
        remote.matches.put(match(finished = false, finTime = 0, score = 0L, syncedAtSec = 999L).toEntity(OWNER))
        remote.matches.put(match(roomId = "room-remote").toEntity(OWNER))
        remote.configure()
        assertTrue(remote.manager.autoSyncIfDue(isWifi = true).success)

        // 本地设备有同一 roomId 的已完成对局 + 一条早于保留期的老对局
        val local = makeDevice(dav, deviceAInitial(), now = EPOCH)
        val finished = match(finished = true, finTime = 300, score = 9999L, syncedAtSec = 1L)
        local.matches.put(finished.toEntity(OWNER))
        val oldMatch = match(roomId = "room-old").toEntity(OWNER).copy(
            eventTime = "2025-01-01 00:00:00",
            eventTimeSec = 1735689600L,
        )
        local.matches.put(oldMatch)
        local.configure()
        val result = local.manager.autoSyncIfDue(isWifi = true)
        assertTrue(result.success)
        assertTrue(result.applied)

        // 本地已完成的那条不能被远端的未完成版本盖掉；远端独有的那条要并进来
        val kept = local.matches.byOwner.getValue(OWNER).getValue("room-1")
        assertTrue(kept.finished)
        assertEquals(300, kept.finTime)
        assertTrue(local.matches.byOwner.getValue(OWNER).containsKey("room-remote"))
        // 本地自带的超保留期老对局不再被上传，远端旧记录也不会被拉回来
        assertTrue(local.matches.byOwner.getValue(OWNER).containsKey("room-old"))
        val deviceId = local.tracker.deviceId()
        val uploaded = dav.snapshot(dav.ownDir(deviceId) + dav.ownSnapshotNames(deviceId).single())
        val uploadedRooms = uploaded.matches.getValue(OWNER).map { it.roomId }
        assertTrue("room-1" in uploadedRooms)
        assertFalse("room-old" in uploadedRooms)
    }

    @Test
    fun remoteMatchEntryIsPreservedInSnapshotDespiteMerge() = runBlocking {
        // 直接验一次小流程：B 的远端快照里对局已在库中、同 roomId 的本地行更完整时快照仍是本地赢家
        val dav = FakeDav()
        val a = makeDevice(dav, deviceAInitial())
        a.matches.put(match(score = 100L).toEntity(OWNER))
        a.configure()
        assertTrue(a.manager.autoSyncIfDue(isWifi = true).success)

        val b = makeDevice(dav, deviceAInitial(), now = EPOCH + 1)
        b.matches.put(match(score = 900L, syncedAtSec = 77L).toEntity(OWNER))
        b.configure()
        assertTrue(b.manager.autoSyncIfDue(isWifi = true).success)
        val bId = b.tracker.deviceId()
        val uploaded = dav.snapshot(dav.ownDir(bId) + dav.ownSnapshotNames(bId).single())
        assertEquals(900L, uploaded.matches.getValue(OWNER).single().score)
    }

    @Test
    fun keepAllDoesNotDeleteAndCountsSurviveRestart() = runBlocking {
        val dav = FakeDav()
        val a = makeDevice(dav, deviceAInitial())
        a.configure()
        a.manager.setKeepSnapshots(0)
        assertEquals(0, a.manager.state.value.config.keepSnapshots)
        assertEquals("0", a.store.map[StoreKey.CLOUD_KEEP_SNAPSHOTS])
        a.matches.put(match().toEntity(OWNER))
        a.details.put(detail().toEntity(OWNER))
        repeat(5) { index ->
            a.clock.now = EPOCH + index
            assertTrue(a.manager.syncNow(manual = true).success)
        }
        val deviceId = a.tracker.deviceId()
        // 全部保留：5 次上传 5 份都在，一次删除请求都没发
        assertEquals(5, dav.ownSnapshotNames(deviceId).size)
        assertTrue(dav.calls.none { it.startsWith("DELETE ") })

        // 重启（同一份存储）后读回保留份数与上次结果计数
        val restarted = makeDevice(dav, a.store.map, now = EPOCH + 99)
        assertEquals(0, restarted.manager.state.value.config.keepSnapshots)
        assertEquals(1, restarted.manager.state.value.lastMatchCount)
        assertEquals(1, restarted.manager.state.value.lastDetailCount)
        assertEquals(EPOCH + 4, restarted.manager.state.value.lastSyncAtSec)

        // 改成保留 3 份：下一次同步后只留最新 3 份
        restarted.manager.setKeepSnapshots(3)
        restarted.clock.now = EPOCH + 100
        assertTrue(restarted.manager.syncNow(manual = true).success)
        assertEquals(3, dav.ownSnapshotNames(deviceId).size)
        assertEquals("3", restarted.store.map[StoreKey.CLOUD_KEEP_SNAPSHOTS])
    }
}

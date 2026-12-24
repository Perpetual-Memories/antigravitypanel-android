package com.nzd.antigravitypanel

import com.nzd.antigravitypanel.data.backup.BackupMatch
import com.nzd.antigravitypanel.data.backup.BackupMatchDetail
import com.nzd.antigravitypanel.data.backup.ZipOutEntry
import com.nzd.antigravitypanel.data.backup.packZip
import com.nzd.antigravitypanel.data.cloud.CloudMerge
import com.nzd.antigravitypanel.data.cloud.CloudSnapshot
import com.nzd.antigravitypanel.data.cloud.CloudSyncConfig
import com.nzd.antigravitypanel.data.cloud.CloudSyncState
import com.nzd.antigravitypanel.data.cloud.CloudSnapshotCodec
import com.nzd.antigravitypanel.data.cloud.CloudSnapshotException
import com.nzd.antigravitypanel.data.cloud.CloudSyncJson
import com.nzd.antigravitypanel.data.cloud.CloudSyncRules
import com.nzd.antigravitypanel.data.cloud.CloudSyncTracker
import com.nzd.antigravitypanel.data.cloud.SyncEntry
import com.nzd.antigravitypanel.data.settings.OverviewSignInItem
import com.nzd.antigravitypanel.data.settings.UserSettings
import com.nzd.antigravitypanel.data.store.KeyValueStore
import com.nzd.antigravitypanel.data.store.StoreKey
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 云同步核心纯逻辑 / 编解码 / 追踪器的主机测试（不依赖 Android Context 与网络）。 */
private class MemoryStore(initial: Map<String, String> = emptyMap()) : KeyValueStore {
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

private const val EXAMPLE_EPOCH = 1797941885L // 2026-12-22 20:18:05 +08:00
private const val OWNER_A = "owner-a"
private const val OWNER_B = "owner-b"

private fun savedAccount(openid: String, cookie: String = "cookie-$openid", lastActiveSec: Long = 100L): String =
    CloudSyncJson.encodeToString(
        com.nzd.antigravitypanel.data.credential.SavedAccount(
            openid = openid,
            cookieRaw = cookie,
            lastActiveSec = lastActiveSec,
        ),
    )

private fun sampleMatch(
    roomId: String = "room-1",
    finished: Boolean = true,
    finTime: Int = 100,
    score: Long = 1000L,
    syncedAtSec: Long = 10L,
): BackupMatch = BackupMatch(
    roomId = roomId,
    openId = "v-open-id",
    eventTime = "2026-12-01 10:00:00",
    eventTimeSec = 1796000000L,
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

private fun sampleDetail(
    roomId: String = "room-1",
    payload: String? = "{\"playerCount\":4}",
    updatedAtSec: Long = 20L,
): BackupMatchDetail = BackupMatchDetail(
    roomId = roomId,
    selfBossDamage = 500L,
    teamBossDamage = 800L,
    rivalBossDamage = 300L,
    updatedAtSec = updatedAtSec,
    payloadJson = payload,
)

class CloudSyncRulesTest {

    @Test
    fun snapshotNameMatchesRequiredFormat() {
        assertEquals("AntigravityPanel_0.2.6_2026-1222-201805.zip", CloudSyncRules.snapshotFileName("0.2.6", EXAMPLE_EPOCH))
        assertEquals("2026-1222-201805", CloudSyncRules.snapshotTimestamp(EXAMPLE_EPOCH))
        val name = CloudSyncRules.snapshotFileName("0.2.6", EXAMPLE_EPOCH)
        assertEquals("0.2.6", CloudSyncRules.snapshotVersionOf(name))
        assertEquals("20261222201805", CloudSyncRules.snapshotSortKey(name))
        assertNull(CloudSyncRules.snapshotSortKey("not-a-snapshot.zip"))
        // 版本里不允许的字符会被替换成 '-'
        assertEquals("AntigravityPanel_1-0-beta_2026-1222-201805.zip", CloudSyncRules.snapshotFileName("1 0/beta", EXAMPLE_EPOCH))
    }

    @Test
    fun snapshotSortKeyOrdersChronologically() {
        val older = CloudSyncRules.snapshotSortKey("AntigravityPanel_0.2.6_2026-1222-201805.zip")!!
        val newer = CloudSyncRules.snapshotSortKey("AntigravityPanel_0.2.6_2026-1223-000001.zip")!!
        assertTrue(newer > older)
        val nextMonth = CloudSyncRules.snapshotSortKey("AntigravityPanel_0.2.7_2027-0101-000000.zip")!!
        assertTrue(nextMonth > newer)
    }

    @Test
    fun validatesServerUrl() {
        assertNull(CloudSyncRules.validateServerUrl("https://dav.jianguoyun.com/dav/"))
        assertNull(CloudSyncRules.validateServerUrl("https://example.com:8443/remote.php/dav/files/u"))
        assertNotNull(CloudSyncRules.validateServerUrl("http://dav.jianguoyun.com/dav"))
        assertNotNull(CloudSyncRules.validateServerUrl("https://user:pass@example.com/dav"))
        assertNotNull(CloudSyncRules.validateServerUrl("https://example.com/dav?x=1"))
        assertNotNull(CloudSyncRules.validateServerUrl("https://example.com/dav#frag"))
        assertNotNull(CloudSyncRules.validateServerUrl(""))
        assertNotNull(CloudSyncRules.validateServerUrl("https://"))
        assertEquals("https://dav.jianguoyun.com/dav", CloudSyncRules.normalizeBaseUrl(" https://dav.jianguoyun.com/dav/// "))
    }

    @Test
    fun validatesRemoteDir() {
        assertNull(CloudSyncRules.validateRemoteDir("/AntigravityPanel/"))
        assertNull(CloudSyncRules.validateRemoteDir("backup/antigravity-panel"))
        assertNotNull(CloudSyncRules.validateRemoteDir(""))
        assertNotNull(CloudSyncRules.validateRemoteDir("../escape"))
        assertNotNull(CloudSyncRules.validateRemoteDir("a/./b"))
        assertNotNull(CloudSyncRules.validateRemoteDir("a%2Fb"))
        assertNotNull(CloudSyncRules.validateRemoteDir("a\\b"))
        assertEquals(listOf("backup", "antigravity-panel"), CloudSyncRules.remoteDirSegments("/backup/antigravity-panel/"))
    }

    @Test
    fun joinsAndEncodesPaths() {
        val base = "https://dav.example.com/dav"
        assertEquals("$base/AntigravityPanel", CloudSyncRules.joinUrl(base, "AntigravityPanel"))
        assertEquals("$base/AntigravityPanel/", CloudSyncRules.joinDirUrl(base, "AntigravityPanel"))
        assertEquals("$base/My%20Dir/%E5%A4%87%E4%BB%BD", CloudSyncRules.joinUrl(base, "My Dir", "备份"))
        assertEquals("abc-DEF_1.2~3", CloudSyncRules.encodePathSegment("abc-DEF_1.2~3"))
    }

    @Test
    fun summaryOmitsFrequencyAndFormatsKeepOptions() {
        val state = CloudSyncState(
            config = CloudSyncConfig(enabled = true, username = "user@example.com", password = "app-pass"),
            lastSyncAtSec = EXAMPLE_EPOCH,
        )
        val summary = CloudSyncRules.summaryText(state)
        assertTrue(summary.startsWith("已开启 · 上次同步 "))
        assertFalse("每" in summary)
        assertFalse("7 天" in summary)
        assertEquals("已开启 · 尚未同步", CloudSyncRules.summaryText(state.copy(lastSyncAtSec = 0)))
        assertEquals("全部保留", CloudSyncRules.keepSnapshotsLabel(0))
        assertEquals("3 份", CloudSyncRules.keepSnapshotsLabel(3))
        assertEquals("50 份", CloudSyncRules.keepSnapshotsLabel(50))
        assertEquals(listOf(3, 5, 10, 20, 30, 40, 50, 0), CloudSyncRules.KEEP_SNAPSHOTS_OPTIONS)
    }

    @Test
    fun readyRequiresEnabledAndCompleteConfig() {
        val base = CloudSyncConfig(username = "user@example.com", password = "app-pass")
        assertFalse(CloudSyncRules.isReadyForSync(base))
        assertTrue(CloudSyncRules.isReadyForSync(base.copy(enabled = true)))
        assertFalse(CloudSyncRules.isReadyForSync(base.copy(enabled = true, password = "")))
        assertFalse(CloudSyncRules.isReadyForSync(base.copy(enabled = true, username = "  ")))
        assertFalse(CloudSyncRules.isReadyForSync(base.copy(enabled = true, url = "http://dav.jianguoyun.com/dav/")))
        assertFalse(CloudSyncRules.isReadyForSync(base.copy(enabled = true, remoteDir = "../escape")))
    }

    @Test
    fun whitelistsOnlySyncableKeys() {
        assertTrue(CloudSyncRules.isTrackedKey("theme_key_color"))
        assertTrue(CloudSyncRules.isTrackedKey("build_plan").not())
        assertTrue(CloudSyncRules.isTrackedKey("account:v1:$OWNER_A:build_plan"))
        assertTrue(CloudSyncRules.isTrackedKey("account:v1:$OWNER_A:pinned_rooms"))
        assertTrue(CloudSyncRules.isTrackedKey("account:v1:$OWNER_A:qq_cookie_raw"))
        assertTrue(CloudSyncRules.isCredentialKey("account:v1:$OWNER_A:qq_cookie_raw"))
        assertFalse(CloudSyncRules.isCredentialKey("account:v1:$OWNER_A:build_plan"))
        assertFalse(CloudSyncRules.isCredentialKey("theme_key_color"))
        // 缓存 / 自动签到去重标记 / 设备级键 / 云同步配置键都不算
        assertFalse(CloudSyncRules.isTrackedKey("account:v1:$OWNER_A:overview_cache"))
        assertFalse(CloudSyncRules.isTrackedKey("account:v1:$OWNER_A:signin_auto_mark"))
        assertFalse(CloudSyncRules.isTrackedKey(StoreKey.YYB_DEVICE_GUID))
        assertFalse(CloudSyncRules.isTrackedKey(StoreKey.WIKI_PROXY_MODE))
        assertFalse(CloudSyncRules.isTrackedKey(StoreKey.CLOUD_PASS))
        assertFalse(CloudSyncRules.isTrackedKey(StoreKey.ACCOUNTS_V1))
    }
}

class CloudMergeTest {

    @Test
    fun entryWinnerIsDeterministic() {
        val a = SyncEntry(100, "dev-a", "x")
        val b = SyncEntry(100, "dev-b", "x")
        assertEquals(b, CloudMerge.betterEntry(a, b))
        assertEquals(b, CloudMerge.betterEntry(b, a))
        assertEquals(SyncEntry(101, "dev-a", "old"), CloudMerge.betterEntry(SyncEntry(101, "dev-a", "old"), a))
        assertEquals(b, CloudMerge.betterEntry(null, b))
        assertEquals(a, CloudMerge.betterEntry(a, null))
        // 墓碑同样按时间胜出
        val tombstone = SyncEntry(200, "dev-c", null)
        assertEquals(tombstone, CloudMerge.betterEntry(a, tombstone))
    }

    @Test
    fun mergeEntryMapsIsOrderIndependent() {
        val a = mapOf("k1" to SyncEntry(10, "a", "1"), "k2" to SyncEntry(20, "a", "2"))
        val b = mapOf("k1" to SyncEntry(11, "b", "1b"), "k2" to SyncEntry(19, "b", "2b"))
        val expected = CloudMerge.mergeEntryMaps(a, b)
        assertEquals(expected, CloudMerge.mergeEntryMaps(b, a))
        assertEquals("1b", expected.getValue("k1").v)
        assertEquals("2", expected.getValue("k2").v)
    }

    @Test
    fun matchWinnerPrefersFinishedThenCompleteness() {
        val unfinished = sampleMatch(finished = false, finTime = 0, score = 0L, syncedAtSec = 999L)
        val finished = sampleMatch(finished = true, finTime = 100, score = 1000L, syncedAtSec = 1L)
        assertEquals(finished, CloudMerge.betterMatch(unfinished, finished))
        assertEquals(finished, CloudMerge.betterMatch(finished, unfinished))

        val newer = sampleMatch(finished = true, finTime = 120, score = 900L, syncedAtSec = 1L)
        assertEquals(newer, CloudMerge.betterMatch(finished, newer))
        val sameA = sampleMatch(score = 500L)
        val sameB = sampleMatch(score = 600L)
        assertEquals(sameB, CloudMerge.betterMatch(sameA, sameB))
        assertEquals(sameB, CloudMerge.betterMatch(sameB, sameA))
    }

    @Test
    fun matchListUnionIsOrderIndependent() {
        val sharedA = sampleMatch(roomId = "r1", score = 1000L)
        val sharedB = sampleMatch(roomId = "r1", score = 2000L)
        val onlyA = sampleMatch(roomId = "r2")
        val onlyB = sampleMatch(roomId = "r3")
        val ab = CloudMerge.mergeMatchLists(listOf(sharedA, onlyA), listOf(sharedB, onlyB))
        val ba = CloudMerge.mergeMatchLists(listOf(sharedB, onlyB), listOf(sharedA, onlyA))
        assertEquals(ab, ba)
        assertEquals(listOf("r1", "r2", "r3"), ab.map { it.roomId })
        assertEquals(2000L, ab.first { it.roomId == "r1" }.score)
    }

    @Test
    fun detailWinnerPrefersPayloadThenUpdatedAt() {
        val noPayload = sampleDetail(payload = null, updatedAtSec = 999L)
        val withPayload = sampleDetail(payload = "{}", updatedAtSec = 1L)
        assertEquals(withPayload, CloudMerge.betterDetail(noPayload, withPayload))
        assertEquals(withPayload, CloudMerge.betterDetail(withPayload, noPayload))
        val newer = sampleDetail(updatedAtSec = 50L)
        assertEquals(newer, CloudMerge.betterDetail(withPayload, newer))
        val mergedA = CloudMerge.mergeDetailLists(listOf(noPayload), listOf(withPayload, newer))
        val mergedB = CloudMerge.mergeDetailLists(listOf(withPayload, newer), listOf(noPayload))
        assertEquals(mergedA, mergedB)
        assertEquals(listOf("room-1"), mergedA.map { it.roomId })
    }
}

class CloudSnapshotCodecTest {

    @Test
    fun roundTripKeepsTombstonesAndBulkData() {
        val deviceId = "0123456789abcdef0123456789abcdef"
        val snapshot = CloudSnapshot(
            deviceId = deviceId,
            appVersion = "0.2.6",
            createdAtSec = EXAMPLE_EPOCH,
            kv = mapOf(
                "theme_key_color" to SyncEntry(100, "dev-a", "-1"),
                "account:v1:$OWNER_A:pinned_rooms" to SyncEntry(101, "dev-a", null),
            ),
            accounts = mapOf(
                OWNER_A to SyncEntry(102, "dev-a", savedAccount(OWNER_A)),
                OWNER_B to SyncEntry(103, "dev-a", null),
            ),
            matches = mapOf(OWNER_A to listOf(sampleMatch())),
            details = mapOf(OWNER_A to listOf(sampleDetail())),
        )
        val bytes = CloudSnapshotCodec.encode(snapshot)
        val back = CloudSnapshotCodec.decode(bytes)
        assertEquals(snapshot, back)
        assertNull(back.kv.getValue("account:v1:$OWNER_A:pinned_rooms").v)
        assertEquals(OWNER_B, back.accounts.keys.first { back.accounts[it]?.v == null })
        assertEquals(1, back.matches.getValue(OWNER_A).size)
        assertEquals("{\"playerCount\":4}", back.details.getValue(OWNER_A).first().payloadJson)
    }

    @Test
    fun rejectsForeignOrBrokenFiles() {
        val deviceId = "0123456789abcdef0123456789abcdef"
        val valid = CloudSnapshot(deviceId = deviceId, appVersion = "0.2.6", createdAtSec = EXAMPLE_EPOCH)

        assertFailsWith<CloudSnapshotException> {
            CloudSnapshotCodec.decode("not a zip".encodeToByteArray())
        }
        assertFailsWith<CloudSnapshotException> {
            CloudSnapshotCodec.decode(packZip(listOf(ZipOutEntry("other.json", "{}".encodeToByteArray()))))
        }
        assertFailsWith<CloudSnapshotException> {
            CloudSnapshotCodec.encode(valid.copy(app = "other-app"))
        }
        assertFailsWith<CloudSnapshotException> {
            CloudSnapshotCodec.encode(valid.copy(deviceId = "bad"))
        }
        // 版本比当前新的快照：手动打一个 format=2 的 zip，读侧必须拒绝
        val futureJson = CloudSyncJson.encodeToString(valid.copy(format = 2))
        val futureZip = packZip(listOf(ZipOutEntry(CloudSnapshotCodec.ENTRY_NAME, futureJson.encodeToByteArray())))
        assertFailsWith<CloudSnapshotException> { CloudSnapshotCodec.decode(futureZip) }
    }
}

class CloudSyncTrackerTest {

    private fun baseStore(): MemoryStore = MemoryStore(
        mapOf(
            "theme_key_color" to "-1",
            StoreKey.ACCOUNTS_V1 to "[${savedAccount(OWNER_A)}]",
            StoreKey.ACTIVE_ACCOUNT_OPENID to OWNER_A,
            "account:v1:$OWNER_A:build_plan" to "plan-1",
            "account:v1:$OWNER_A:qq_cookie_raw" to "qq-cookie",
            "account:v1:$OWNER_A:overview_cache" to "{}",
            StoreKey.YYB_DEVICE_GUID to "device-guid",
        ),
    )

    @Test
    fun seedsExistingDataAndTracksWhitelistedWrites() = runBlocking {
        val base = baseStore()
        var now = 1000L
        val tracker = CloudSyncTracker(base) { now }

        val seeded = tracker.currentMeta()
        assertEquals("-1", seeded.kv.getValue("theme_key_color").v)
        assertEquals("plan-1", seeded.kv.getValue("account:v1:$OWNER_A:build_plan").v)
        assertEquals("qq-cookie", seeded.kv.getValue("account:v1:$OWNER_A:qq_cookie_raw").v)
        assertFalse("account:v1:$OWNER_A:overview_cache" in seeded.kv)
        assertFalse(StoreKey.YYB_DEVICE_GUID in seeded.kv)
        assertNotNull(seeded.accounts[OWNER_A]?.v)

        tracker.write("theme_key_color", "5")
        val after = tracker.currentMeta()
        assertEquals("5", after.kv.getValue("theme_key_color").v)
        assertEquals(1001L, after.kv.getValue("theme_key_color").t) // max(now, prev.t + 1)
        assertEquals(32, after.kv.getValue("theme_key_color").o.length)

        // 缓存 / 设备级写入不产生同步条目，也不在同步元数据里出现
        tracker.write("account:v1:$OWNER_A:overview_cache", "{\"x\":1}")
        tracker.write(StoreKey.YYB_DEVICE_GUID, "other-guid")
        assertFalse("account:v1:$OWNER_A:overview_cache" in tracker.currentMeta().kv)
        assertFalse("account:v1:$OWNER_A:overview_cache" in tracker.localEntries(true).first)
        // 设备级键照常写进存储，只是不进同步元数据
        assertEquals("other-guid", base.map[StoreKey.YYB_DEVICE_GUID])
        assertFalse(StoreKey.YYB_DEVICE_GUID in tracker.currentMeta().kv)

        // 本地删除 = 墓碑
        tracker.remove("account:v1:$OWNER_A:favorite_rooms")
        val tomb = tracker.currentMeta().kv.getValue("account:v1:$OWNER_A:favorite_rooms")
        assertEquals(1000L, tomb.t)
        assertNull(tomb.v)

        // 凭证过滤
        val (kvNoCred, accNoCred) = tracker.localEntries(includeCredentials = false)
        assertFalse("account:v1:$OWNER_A:qq_cookie_raw" in kvNoCred)
        assertTrue(accNoCred.isEmpty())
        assertTrue("account:v1:$OWNER_A:build_plan" in kvNoCred)
        val (kvCred, accCred) = tracker.localEntries(includeCredentials = true)
        assertTrue("account:v1:$OWNER_A:qq_cookie_raw" in kvCred)
        assertNotNull(accCred[OWNER_A]?.v)
        now = 2000L
    }

    @Test
    fun accountsDiffProducesTombstonesAndKeepsThemStable() = runBlocking {
        val base = baseStore()
        var now = 1000L
        val tracker = CloudSyncTracker(base) { now }
        tracker.currentMeta() // seed

        now = 1100L
        tracker.write(StoreKey.ACCOUNTS_V1, "[${savedAccount(OWNER_B, lastActiveSec = 200L)}]")
        val meta = tracker.currentMeta().accounts
        assertNull(meta.getValue(OWNER_A).v)
        assertEquals(1100L, meta.getValue(OWNER_A).t)
        assertNotNull(meta.getValue(OWNER_B).v)

        // 再写一次同一张表：墓碑不应被续时间
        now = 1200L
        tracker.write(StoreKey.ACCOUNTS_V1, "[${savedAccount(OWNER_B, lastActiveSec = 200L)}]")
        assertEquals(1100L, tracker.currentMeta().accounts.getValue(OWNER_A).t)
        assertEquals(1100L, tracker.currentMeta().accounts.getValue(OWNER_B).t)
    }

    @Test
    fun mergeAndApplyKeepsRemoteTimestampsAndGatesCredentials() = runBlocking {
        val base = baseStore()
        var now = 1000L
        val tracker = CloudSyncTracker(base) { now }
        tracker.currentMeta()
        now = 1001L
        tracker.write("theme_key_color", "5")

        val outcome = tracker.mergeAndApply(
            remoteKv = mapOf(
                "theme_key_color" to SyncEntry(2000, "dev-remote", "-2"),
                "account:v1:$OWNER_A:build_plan" to SyncEntry(500, "dev-remote", "old-plan"),
                "account:v1:$OWNER_A:qq_cookie_raw" to SyncEntry(2000, "dev-remote", "remote-qq"),
                "not-tracked" to SyncEntry(3000, "dev-remote", "x"),
            ),
            remoteAccounts = mapOf(OWNER_B to SyncEntry(2000, "dev-remote", savedAccount(OWNER_B))),
            includeCredentials = false,
        )
        assertTrue(outcome.changed)
        assertFalse(outcome.accountsChanged)
        assertEquals("-2", base.map["theme_key_color"])
        assertEquals("plan-1", base.map["account:v1:$OWNER_A:build_plan"]) // 本地 1000 > 远端 500
        assertEquals("qq-cookie", base.map["account:v1:$OWNER_A:qq_cookie_raw"]) // 凭证开关关：不应用
        assertNull(base.map["not-tracked"])

        val meta = tracker.currentMeta()
        // 远端赢家的 (t, o) 必须原样保留，不能被记成「现在」
        assertEquals(SyncEntry(2000, "dev-remote", "-2"), meta.kv["theme_key_color"])
        assertEquals(1000L, meta.kv.getValue("account:v1:$OWNER_A:build_plan").t)
        assertNull(meta.accounts[OWNER_B])
        assertTrue(CloudSyncRules.isDeviceId(base.map.getValue(StoreKey.CLOUD_DEVICE_ID)))
    }

    @Test
    fun mergeAndApplyWithCredentialsRebuildsAccountsAndSelectsActive() = runBlocking {
        val base = MemoryStore()
        val tracker = CloudSyncTracker(base) { 5000L }
        val remoteAccount = savedAccount(OWNER_A, cookie = "cookie-remote", lastActiveSec = 300L)
        val outcome = tracker.mergeAndApply(
            remoteKv = mapOf("account:v1:$OWNER_A:qq_cookie_raw" to SyncEntry(2000, "dev-r", "qq-remote")),
            remoteAccounts = mapOf(OWNER_A to SyncEntry(2000, "dev-r", remoteAccount)),
            includeCredentials = true,
        )
        assertTrue(outcome.changed)
        assertTrue(outcome.accountsChanged)
        assertTrue(base.map.getValue(StoreKey.ACCOUNTS_V1).contains(OWNER_A))
        assertEquals(OWNER_A, base.map[StoreKey.ACTIVE_ACCOUNT_OPENID])
        assertEquals("cookie-remote", base.map[StoreKey.COOKIE_RAW])
        assertEquals("qq-remote", base.map["account:v1:$OWNER_A:qq_cookie_raw"])
        // 元数据里保持远端时间戳
        assertEquals(2000L, tracker.currentMeta().accounts.getValue(OWNER_A).t)

        // 远端墓碑删掉账号
        val remove = tracker.mergeAndApply(
            remoteKv = emptyMap(),
            remoteAccounts = mapOf(OWNER_A to SyncEntry(3000, "dev-r", null)),
            includeCredentials = true,
        )
        assertTrue(remove.changed)
        assertTrue(remove.accountsChanged)
        assertEquals("[]", base.map[StoreKey.ACCOUNTS_V1])
        assertNull(tracker.currentMeta().accounts.getValue(OWNER_A).v)
    }
}

class OverviewSignInItemTest {

    @Test
    fun encodeDecodeRoundTripAndEmptyIsNotEmptyDefault() {
        assertEquals(OverviewSignInItem.DEFAULT, OverviewSignInItem.decode(null))
        assertTrue(OverviewSignInItem.decode("").isEmpty())
        val picked = setOf(OverviewSignInItem.MINI_PROGRAM, OverviewSignInItem.SUPERCORE)
        val encoded = OverviewSignInItem.encode(picked)
        assertEquals("MINI_PROGRAM,SUPERCORE", encoded)
        assertEquals(picked, OverviewSignInItem.decode(encoded))
        // 认不出来的名字直接丢掉
        assertEquals(picked, OverviewSignInItem.decode("MINI_PROGRAM,UNKNOWN,SUPERCORE"))
    }

    @Test
    fun migratesLegacySwitchAndPersistsNewKey() = runBlocking {
        // 旧开关 "1"（隐藏除小程序外的签到）→ 只留小程序
        val legacyOn = MemoryStore(mapOf(StoreKey.OVERVIEW_HIDE_EXTRA_SIGNIN to "1"))
        val settingsOn = UserSettings(legacyOn)
        settingsOn.restore()
        assertEquals(setOf(OverviewSignInItem.MINI_PROGRAM), settingsOn.overviewSignInItems.value)

        // 旧开关 "0" / 没写过 → 四块全显示
        val legacyOff = MemoryStore(mapOf(StoreKey.OVERVIEW_HIDE_EXTRA_SIGNIN to "0"))
        val settingsOff = UserSettings(legacyOff)
        settingsOff.restore()
        assertEquals(OverviewSignInItem.DEFAULT, settingsOff.overviewSignInItems.value)

        // 新设置落盘：新键存名字集合，旧键按「是否只剩小程序」派生
        val store = MemoryStore()
        val settings = UserSettings(store)
        settings.restore()
        val picked = setOf(OverviewSignInItem.QQ_GIFT, OverviewSignInItem.SUPERCORE)
        settings.setOverviewSignInItems(picked)
        assertEquals(picked, settings.overviewSignInItems.value)
        assertEquals("QQ_GIFT,SUPERCORE", store.map[StoreKey.OVERVIEW_SIGNIN_ITEMS])
        assertEquals("0", store.map[StoreKey.OVERVIEW_HIDE_EXTRA_SIGNIN])
        val reloaded = UserSettings(store)
        reloaded.restore()
        assertEquals(picked, reloaded.overviewSignInItems.value)

        // 全部取消：空串是合法值，不能被当成「没设置过」回退到默认
        settings.setOverviewSignInItems(emptySet())
        assertEquals("", store.map[StoreKey.OVERVIEW_SIGNIN_ITEMS])
        assertEquals("1", store.map[StoreKey.OVERVIEW_HIDE_EXTRA_SIGNIN])
        val reloadedEmpty = UserSettings(store)
        reloadedEmpty.restore()
        assertTrue(reloadedEmpty.overviewSignInItems.value.isEmpty())
    }
}

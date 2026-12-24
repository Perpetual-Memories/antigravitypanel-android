package com.nzd.antigravitypanel.data.cloud

import com.nzd.antigravitypanel.data.backup.BackupMatch
import com.nzd.antigravitypanel.data.backup.BackupMatchDetail
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** 快照里的 app 标识，解析时用来挡掉不是本应用的文件。 */
const val CLOUD_SNAPSHOT_APP = "antigravity-panel"

/** 快照类型（目前只有全量快照这一种）。 */
const val CLOUD_SNAPSHOT_KIND = "snapshot"

/**
 * 快照格式版本。只在**不兼容**的改动时加一（删字段、改语义）：
 * 读的时候 `ignoreUnknownKeys`，老版本读到新字段当没看见。
 */
const val CLOUD_SNAPSHOT_FORMAT = 1

/**
 * 一个同步条目。
 *
 * - [t]：这个值的版本时间（epoch 秒）。
 * - [o]：写下这个值的设备 ID。时间相同时按设备 ID 决胜，保证多设备合并结果唯一。
 * - [v]：值；`null` 是墓碑（明确表示删除），和空串 `""` 不是一回事
 *   （例如 `score_wan_targets = ""` 有业务含义：全部显示完整数字）。
 */
@Serializable
data class SyncEntry(
    val t: Long = 0L,
    val o: String = "",
    val v: String? = null,
)

/**
 * 本机同步元数据，存在该设备自己的加密存储里（不参与同步）。
 *
 * [kv] 的 key 是**实际落盘的键**：全局键用原文（如 `build_plan` 是账号级，
 * 所以会带 `account:v1:<openid>:` 前缀），账号级键是 `account:v1:<openid>:<key>`。
 * [accounts] 把 `accounts_v1` 整表按 openid 拆成条目：整表 LWW 会丢账号 / 复活已删账号。
 */
@Serializable
data class SyncMeta(
    val version: Int = 1,
    val kv: Map<String, SyncEntry> = emptyMap(),
    val accounts: Map<String, SyncEntry> = emptyMap(),
)

/** 一次全量上传的内容：小状态 + 账号凭证（可选）+ 所有账号的对局与详情。 */
@Serializable
data class CloudSnapshot(
    val app: String = CLOUD_SNAPSHOT_APP,
    val kind: String = CLOUD_SNAPSHOT_KIND,
    val format: Int = CLOUD_SNAPSHOT_FORMAT,
    val deviceId: String = "",
    /** 写这份快照时的应用版本名（只用于排查）。 */
    val appVersion: String = "",
    val createdAtSec: Long = 0L,
    val kv: Map<String, SyncEntry> = emptyMap(),
    val accounts: Map<String, SyncEntry> = emptyMap(),
    val matches: Map<String, List<BackupMatch>> = emptyMap(),
    val details: Map<String, List<BackupMatchDetail>> = emptyMap(),
)

/** 快照 / 元数据共用的 JSON：宽松读、写全默认值。 */
val CloudSyncJson: Json = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
    encodeDefaults = true
}

/** 云同步配置。字段都存在设备级 KV 里，永不随快照上传。 */
data class CloudSyncConfig(
    val enabled: Boolean = false,
    val url: String = CloudSyncRules.DEFAULT_URL,
    val username: String = "",
    val password: String = "",
    val remoteDir: String = CloudSyncRules.DEFAULT_REMOTE_DIR,
    val freqDays: Int = CloudSyncRules.DEFAULT_FREQ_DAYS,
    val keepSnapshots: Int = CloudSyncRules.DEFAULT_KEEP_SNAPSHOTS,
    val wifiOnly: Boolean = CloudSyncRules.DEFAULT_WIFI_ONLY,
    val syncCredentials: Boolean = CloudSyncRules.DEFAULT_SYNC_CREDENTIALS,
) {
    /** 连接配置是否完整且合法。不合法时同步直接跳过 / 报对应的校验错误。 */
    fun validationError(): String? {
        CloudSyncRules.validateServerUrl(url)?.let { return it }
        CloudSyncRules.validateRemoteDir(remoteDir)?.let { return it }
        if (username.isBlank()) return "请填写 WebDAV 账号"
        if (password.isEmpty()) return "请填写 WebDAV 应用密码"
        return null
    }
}

/** 云同步页面观察的状态。 */
data class CloudSyncState(
    val config: CloudSyncConfig = CloudSyncConfig(),
    val lastSyncAtSec: Long = 0L,
    val lastMatchCount: Int = 0,
    val lastDetailCount: Int = 0,
    val lastError: String = "",
    val running: Boolean = false,
    val testing: Boolean = false,
    /** 最近一次操作的结果提示（测试连接 / 保存 / 等待 Wi-Fi；同步结果并在「上次结果」行里，不走这里）。 */
    val notice: String = "",
    val noticeIsError: Boolean = false,
)

/** 一次同步调用的结果。`ran = false` 表示还没开始就被跳过（没到期 / 等 Wi-Fi / 忙）。 */
data class CloudSyncResult(
    val ran: Boolean = false,
    val success: Boolean = false,
    /** 远端数据是否真的改写了本地（决定了要不要触发界面重载）。 */
    val applied: Boolean = false,
    val uploaded: Boolean = false,
    val matchCount: Int = 0,
    val error: String = "",
    val skipReason: String = "",
)

/** 「测试连接」的结果。 */
data class CloudTestOutcome(
    val ok: Boolean,
    val message: String,
)

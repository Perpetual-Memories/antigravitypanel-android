package com.nzd.antigravitypanel.data.cloud

import com.nzd.antigravitypanel.data.store.StoreKey
import com.nzd.antigravitypanel.util.SERVER_UTC_OFFSET_SECONDS
import com.nzd.antigravitypanel.util.civilFromDays

/**
 * 云同步的固定口径：白名单、地址/目录校验、远端文件名与时间格式。
 *
 * 白名单是**实际落盘的键**（`KeyValueStore` 看到的那个）：
 * - 全局设置写的是裸键（`theme_key_color` 等）；
 * - 账号级数据 / 凭证写的是 `account:v1:<openid>:<key>`（由 `AccountScopedKeyValueStore` 解析）。
 *
 * 不在这里的一律不同步：缓存（可重新拉）、自动签到去重标记（带本机日期语义）、
 * 应用宝设备指纹 / 深链（设备级），以及云同步自己的配置键。
 */
object CloudSyncRules {

    const val DEFAULT_URL = "https://dav.jianguoyun.com/dav/"
    const val DEFAULT_REMOTE_DIR = "AntigravityPanel"

    /** 快照文件名前缀：`AntigravityPanel_<版本>_<yyyy-MMdd-HHmmss>.zip`。 */
    const val SNAPSHOT_PREFIX = "AntigravityPanel"
    const val SNAPSHOT_EXTENSION = "zip"

    /** 每台设备在远端保留最近几份快照；0 表示全部保留（不删旧文件）。默认 3 份。 */
    val KEEP_SNAPSHOTS_OPTIONS = listOf(3, 5, 10, 20, 30, 40, 50, 0)
    const val DEFAULT_KEEP_SNAPSHOTS = 3

    /** 自动同步周期（天）：每天 / 每 3 天 / 每 7 天。 */
    val FREQ_OPTIONS = listOf(1, 3, 7)
    const val DEFAULT_FREQ_DAYS = 7
    const val DEFAULT_WIFI_ONLY = true
    const val DEFAULT_SYNC_CREDENTIALS = false

    /** 账号命名空间前缀，和 `AccountScopedKeyValueStore` 的 `accountScopedKey` 保持一致。 */
    private const val ACCOUNT_PREFIX = "account:v1:"

    /**
     * 全局设置：主题、显示、刷新、签到自动开关、积分单位、赛季筛选等。
     * 不包含任何设备级键（设备指纹、深链、代理模式标记、引导同意版本）。
     */
    val GLOBAL_KEYS: Set<String> = setOf(
        StoreKey.RETENTION_MONTHS,
        StoreKey.COLOR_MODE,
        StoreKey.THEME_KEY_COLOR,
        StoreKey.THEME_PALETTE_STYLE,
        StoreKey.THEME_COLOR_SPEC,
        StoreKey.THEME_PURE_BLACK,
        StoreKey.PAGE_SCALE,
        StoreKey.BLUR_ENABLED,
        StoreKey.PREDICTIVE_BACK_ENABLED,
        StoreKey.PAGER_GESTURE_MODE,
        StoreKey.AUTO_REFRESH_MINUTES,
        StoreKey.PREDICTIVE_BACK_TRANSLATION,
        StoreKey.SIGNIN_AUTO,
        StoreKey.WELFARE_TASK_AUTO_CLAIM,
        StoreKey.QQ_GIFT_AUTO_CLAIM,
        StoreKey.XINYUE_AUTO_CLAIM,
        StoreKey.SUPERCORE_AUTO,
        StoreKey.TOP_BAR_ACCOUNT,
        StoreKey.OVERVIEW_HIDE_EXTRA_SIGNIN,
        StoreKey.OVERVIEW_SIGNIN_ITEMS,
        StoreKey.COMPOSITE_SCORE,
        StoreKey.SCORE_WAN_TARGETS,
        StoreKey.MAP_SEASON_FILTER_HUNT,
        StoreKey.MAP_SEASON_FILTER_TOWER,
        StoreKey.MAP_HIDE_COMPLETED,
        StoreKey.HIDE_MECHA_IN_HISTORY,
        StoreKey.OVERVIEW_ONLINE_CARD,
        StoreKey.OVERVIEW_SMALL_GOAL,
    )

    /** 每账号的本地用户数据（不含登录态）。 */
    val ACCOUNT_DATA_KEYS: Set<String> = setOf(
        StoreKey.BUILD_PLAN,
        StoreKey.PINNED_ROOMS,
        StoreKey.FAVORITE_ROOMS,
    )

    /** 每账号的登录凭证；只有打开「同步登录凭证」时才进快照 / 才从远端应用。 */
    val ACCOUNT_CREDENTIAL_KEYS: Set<String> = setOf(
        StoreKey.QQ_COOKIE_RAW,
        StoreKey.XINYUE_CREDENTIAL_RAW,
        StoreKey.SUPERCORE_CREDENTIAL_RAW,
        StoreKey.SUPERCORE_ACTIVITY_URL,
        StoreKey.SUPERCORE_ROLE_KEY,
    )

    /** 快照 JSON 里的设备 ID / 远端设备目录名：32 位小写十六进制。 */
    private val DEVICE_ID_REGEX = Regex("^[0-9a-f]{32}$")

    /**
     * 远端文件名：`AntigravityPanel_<版本>_<yyyy-MMdd-HHmmss>.zip`。
     * 版本只允许 `[A-Za-z0-9._-]`，其它字符在生成前会被替换成 `-`。
     */
    private val SNAPSHOT_NAME_REGEX = Regex("^AntigravityPanel_([A-Za-z0-9._-]+)_(\\d{4})-(\\d{4})-(\\d{6})\\.zip$")

    fun accountKey(openid: String, key: String): String = "$ACCOUNT_PREFIX$openid:$key"

    /** 解析 `account:v1:<openid>:<key>`；不是账号键时返回 null。 */
    fun splitAccountKey(resolvedKey: String): Pair<String, String>? {
        if (!resolvedKey.startsWith(ACCOUNT_PREFIX)) return null
        val rest = resolvedKey.removePrefix(ACCOUNT_PREFIX)
        val idx = rest.indexOf(':')
        if (idx <= 0 || idx >= rest.lastIndex) return null
        return rest.substring(0, idx) to rest.substring(idx + 1)
    }

    /** 这个落盘键是不是需要记时间戳的可同步键（含凭证键，凭证开关只影响是否进快照）。 */
    fun isTrackedKey(resolvedKey: String): Boolean {
        if (resolvedKey in GLOBAL_KEYS) return true
        val inner = splitAccountKey(resolvedKey)?.second ?: return false
        return inner in ACCOUNT_DATA_KEYS || inner in ACCOUNT_CREDENTIAL_KEYS
    }

    /** 是不是凭证类键（只在「同步登录凭证」打开时上传 / 应用）。 */
    fun isCredentialKey(resolvedKey: String): Boolean {
        val inner = splitAccountKey(resolvedKey)?.second ?: return false
        return inner in ACCOUNT_CREDENTIAL_KEYS
    }

    fun isDeviceId(text: String): Boolean = DEVICE_ID_REGEX.matches(text)

    // ---------------- 地址 / 目录校验 ----------------

    /** 校验服务器地址。合法返回 null，否则返回能直接给用户看的中文。 */
    fun validateServerUrl(raw: String): String? {
        val url = raw.trim()
        if (url.isEmpty()) return "请填写 WebDAV 服务器地址"
        if (!url.startsWith("https://", ignoreCase = true)) return "服务器地址必须以 https:// 开头"
        val rest = url.substring(8)
        val authority = rest.substringBefore('/').substringBefore('?').substringBefore('#')
        if (authority.isEmpty()) return "服务器地址缺少主机名"
        if (authority.contains('@')) return "服务器地址里不要带账号或密码"
        if (authority.startsWith(":") || authority.endsWith(":")) return "服务器地址缺少主机名"
        if (url.contains('?') || url.contains('#')) return "服务器地址不要带查询参数或片段"
        if (url.any { it.isWhitespace() || it.isISOControl() }) return "服务器地址格式不正确"
        return null
    }

    fun normalizeBaseUrl(raw: String): String = raw.trim().trimEnd('/')

    /** 校验远端目录（相对服务器地址的普通路径段）。合法返回 null。 */
    fun validateRemoteDir(raw: String): String? {
        val dir = raw.trim().trim('/')
        if (dir.isEmpty()) return "请填写远端目录"
        if (dir.length > 200) return "远端目录太长"
        val segments = dir.split('/')
        for (seg in segments) {
            if (seg.isEmpty() || seg == "." || seg == "..") return "远端目录路径不正确"
            if (seg.any { it == '%' || it == '\\' || it == '?' || it == '#' || it.isISOControl() }) {
                return "远端目录不要包含 % \\ ? # 等字符"
            }
        }
        return null
    }

    fun normalizeRemoteDir(raw: String): String = raw.trim().trim('/')

    /** 对已校验的目录返回拆好的路径段。 */
    fun remoteDirSegments(raw: String): List<String> = normalizeRemoteDir(raw).split('/').filter { it.isNotEmpty() }

    // ---------------- URL 拼接 / 编码 ----------------

    private const val HEX = "0123456789ABCDEF"

    /** 逐字节 percent-encode 一个路径段（保留 RFC 3986 unreserved）。 */
    fun encodePathSegment(segment: String): String {
        val bytes = segment.encodeToByteArray()
        val sb = StringBuilder(bytes.size)
        for (byte in bytes) {
            val c = byte.toInt() and 0xFF
            val unreserved = (c in 'A'.code..'Z'.code) || (c in 'a'.code..'z'.code) ||
                (c in '0'.code..'9'.code) || c == '-'.code || c == '.'.code || c == '_'.code || c == '~'.code
            if (unreserved) {
                sb.append(c.toChar())
            } else {
                sb.append('%')
                sb.append(HEX[c ushr 4])
                sb.append(HEX[c and 0x0F])
            }
        }
        return sb.toString()
    }

    /** 在已编码的 base 后面接若干未编码的路径段（每段单独编码）。 */
    fun joinUrl(base: String, vararg segments: String): String {
        val b = base.trim().trimEnd('/')
        if (segments.isEmpty()) return b
        return b + "/" + segments.joinToString("/") { encodePathSegment(it) }
    }

    /** 目录 URL：保证以 `/` 结尾（坚果云要求目录列表 / MKCOL 带结尾斜杠）。 */
    fun joinDirUrl(base: String, vararg segments: String): String = joinUrl(base, *segments) + "/"

    // ---------------- 时间 / 文件名 ----------------

    /**
     * 快照时间戳：`yyyy-MMdd-HHmmss`，按北京时间（UTC+8）切。
     * 例：2026-12-22 20:18:05 → `2026-1222-201805`。
     */
    fun snapshotTimestamp(epochSec: Long): String {
        val local = epochSec + SERVER_UTC_OFFSET_SECONDS
        val days = Math.floorDiv(local, 86_400L)
        val timeOfDay = (local - days * 86_400L).toInt()
        val (year, month, day) = civilFromDays(days)
        val hour = timeOfDay / 3600
        val minute = (timeOfDay % 3600) / 60
        val second = timeOfDay % 60
        return buildString(17) {
            append(year.toString().padStart(4, '0'))
            append('-')
            append(month.toString().padStart(2, '0'))
            append(day.toString().padStart(2, '0'))
            append('-')
            append(hour.toString().padStart(2, '0'))
            append(minute.toString().padStart(2, '0'))
            append(second.toString().padStart(2, '0'))
        }
    }

    /** 版本名里只留文件名安全字符。 */
    fun sanitizeVersion(versionName: String): String {
        val raw = versionName.trim().ifEmpty { "0" }
        val cleaned = buildString(raw.length) {
            for (ch in raw) {
                val ok = (ch in 'a'..'z') || (ch in 'A'..'Z') || (ch in '0'..'9') || ch == '.' || ch == '-' || ch == '_'
                append(if (ok) ch else '-')
            }
        }.trim('-')
        return cleaned.ifEmpty { "0" }
    }

    /** 例：`AntigravityPanel_0.2.6_2026-1222-201805.zip`。 */
    fun snapshotFileName(versionName: String, epochSec: Long): String =
        "${SNAPSHOT_PREFIX}_${sanitizeVersion(versionName)}_${snapshotTimestamp(epochSec)}.$SNAPSHOT_EXTENSION"

    /** 文件名里的版本号；不是本应用快照名返回 null。 */
    fun snapshotVersionOf(name: String): String? =
        SNAPSHOT_NAME_REGEX.matchEntire(name)?.groupValues?.getOrNull(1)

    /** 排序键 `yyyyMMddHHmmss`；不是本应用快照名返回 null。 */
    fun snapshotSortKey(name: String): String? {
        val m = SNAPSHOT_NAME_REGEX.matchEntire(name) ?: return null
        return m.groupValues[2] + m.groupValues[3] + m.groupValues[4]
    }

    // ---------------- 界面文案 ----------------

    fun freqLabel(days: Int): String = when (days) {
        1 -> "每天"
        3 -> "每 3 天"
        7 -> "每 7 天"
        else -> "每 $days 天"
    }

    /** 「保留最近同步份数」下拉的显示文案；0 = 全部保留。 */
    fun keepSnapshotsLabel(count: Int): String = if (count <= 0) "全部保留" else "$count 份"

    /** 设置页摘要 / 状态行用的短时间：`yyyy-MM-dd HH:mm`（北京时间）。 */
    fun formatDateTime(epochSec: Long): String {
        if (epochSec <= 0) return "—"
        val local = epochSec + SERVER_UTC_OFFSET_SECONDS
        val days = Math.floorDiv(local, 86_400L)
        val timeOfDay = (local - days * 86_400L).toInt()
        val (year, month, day) = civilFromDays(days)
        val hour = timeOfDay / 3600
        val minute = (timeOfDay % 3600) / 60
        return buildString(16) {
            append(year.toString().padStart(4, '0'))
            append('-')
            append(month.toString().padStart(2, '0'))
            append('-')
            append(day.toString().padStart(2, '0'))
            append(' ')
            append(hour.toString().padStart(2, '0'))
            append(':')
            append(minute.toString().padStart(2, '0'))
        }
    }

    /** 已开启且服务器地址 / 账号 / 应用密码 / 远端目录都合法：设置页云同步副标题变绿的条件。 */
    fun isReadyForSync(config: CloudSyncConfig): Boolean =
        config.enabled && config.validationError() == null

    fun summaryText(state: CloudSyncState): String {
        val cfg = state.config
        if (!cfg.enabled) return "未开启"
        if (cfg.username.isBlank() || cfg.password.isEmpty()) return "已开启 · 尚未填写账号"
        val last = if (state.lastSyncAtSec > 0) "上次同步 ${formatDateTime(state.lastSyncAtSec)}" else "尚未同步"
        return "已开启 · $last"
    }
}

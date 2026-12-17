package com.nzd.antigravitypanel.data.repo

import com.nzd.antigravitypanel.data.remote.dto.GoldenDropDto
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 金品掉落记录（`season.report.goldenItems`）的落盘缓存。
 *
 * 存在的理由和 [MapStatsCache] / [MapDropsCache] 一样：二级页一打开就该有东西看。
 * 另外它比那两份更重要一点 —— 掉落记录**没有本地库兜底**，不缓存的话断网时
 * 这一页就只剩一句错误提示。
 *
 * @param total 服务端给的总条数。和 `items.size` 可能不等（以后服务端若改成
 *   截断下发），UI 要靠它说清楚"只显示了最近 N 条"。
 */
@Serializable
data class DropLogCache(
    val items: List<GoldenDropDto> = emptyList(),
    val total: Int = 0,
    val savedAtSec: Long = 0,
)

/**
 * 编解码。和别的缓存一样只开 `ignoreUnknownKeys` + `isLenient`：
 * 以后服务端加字段时老缓存不会把 app 搞崩，少字段走默认值。
 * 解析不出来返回 null，调用方当"没有缓存"处理。
 */
object DropLogCacheCodec {
    private val Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    fun encode(cache: DropLogCache): String = Json.encodeToString(cache)

    fun decode(raw: String): DropLogCache? =
        runCatching { Json.decodeFromString<DropLogCache>(raw) }.getOrNull()
}

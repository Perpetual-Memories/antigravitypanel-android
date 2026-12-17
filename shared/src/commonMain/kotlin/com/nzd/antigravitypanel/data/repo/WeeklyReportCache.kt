package com.nzd.antigravitypanel.data.repo

import com.nzd.antigravitypanel.data.remote.dto.WeeklyHuntDto
import com.nzd.antigravitypanel.data.remote.dto.WeeklyItemInfoDto
import com.nzd.antigravitypanel.data.remote.dto.WeeklyKeywordDto
import com.nzd.antigravitypanel.data.remote.dto.WeeklyOverviewDto
import com.nzd.antigravitypanel.data.remote.dto.WeeklyPartnerDto
import com.nzd.antigravitypanel.data.remote.dto.WeeklyTowerDto
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 周报的落盘缓存。
 *
 * 目的和别的二级页缓存一致：页面一打开就该有东西看，而不是先空一屏再"唰"地填上。
 * **但它有一个别处没有的约束**：周报是按周切的，缓存跨周就不能再拿出来 ——
 * 顶栏写着「第 44 周周报」，里面摆的却是第 43 周的数字，比空着更糟。
 * 所以 [dtstatdate] 是这份缓存的一部分，调用方要拿它和"现在的上周"比一次。
 *
 * @param weekIndex 顶栏标题用的周序号，和区间一起缓存，免得回填时再算一遍时间。
 */
@Serializable
data class WeeklyReportCache(
    val dtstatdate: String = "",
    val rangeLabel: String = "",
    val weekIndex: Int = 0,
    val overview: WeeklyOverviewDto? = null,
    val itemInfo: WeeklyItemInfoDto? = null,
    val hunt: WeeklyHuntDto? = null,
    val tower: WeeklyTowerDto? = null,
    val keyword: WeeklyKeywordDto? = null,
    val partner: WeeklyPartnerDto? = null,
    val savedAtSec: Long = 0,
)

/**
 * 编解码。和别的缓存一样只开 `ignoreUnknownKeys` + `isLenient`：服务端加字段时
 * 老缓存不会把 app 搞崩，少字段走默认值。解析不出来返回 null，当"没有缓存"处理。
 */
object WeeklyReportCacheCodec {
    private val Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        explicitNulls = false
    }

    fun encode(cache: WeeklyReportCache): String = Json.encodeToString(cache)

    fun decode(raw: String): WeeklyReportCache? =
        runCatching { Json.decodeFromString<WeeklyReportCache>(raw) }.getOrNull()
}

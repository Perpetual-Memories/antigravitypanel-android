package com.nzd.antigravitypanel.domain

import com.nzd.antigravitypanel.util.SERVER_UTC_OFFSET_SECONDS
import com.nzd.antigravitypanel.util.civilFromDays
import com.nzd.antigravitypanel.util.daysFromCivil

private const val SECONDS_PER_DAY = 24L * 3600L

/**
 * 周报的统计区间：**上一个完整的自然周**（周一到周日），按北京时间切。
 *
 * 服务端只认一个 `dtstatdate`（上周周日的 `yyyyMMdd`），区间是我们自己算出来给 UI 看的。
 * 口径必须和官方 H5 一致，见 `act.js` 的 `getLastWeekMondayAndSunday`：
 *
 * ```js
 * const daysToLastMonday = dayOfWeek === 0 ? 6 : dayOfWeek - 1;
 * lastMonday = today - daysToLastMonday - 7;
 * ```
 *
 * 也就是"本周的周一再往前推 7 天"。所以**周一当天打开时拿到的是上周**，
 * 不是"最近 7 天"，也不是"上一个周日之前的那一周"。
 *
 * @param dtstatdate 上周周日，`yyyyMMdd`，直接喂给 `weekly.report.*`。
 * @param rangeLabel 展示用的区间，形如 `11.02 - 11.08`。
 * @param weekIndex 第几周（见 [weekIndexOf]），顶栏「第 N 周周报」用它。
 */
data class WeeklyPeriod(
    val dtstatdate: String,
    val rangeLabel: String,
    val weekIndex: Int,
) {
    /** 顶栏标题。例：`第44周周报`。 */
    val title: String get() = "第${weekIndex}周周报"
}

/**
 * 算 [nowSec] 所在时刻的"上一个自然周"。
 *
 * 全部走整数天运算（[civilFromDays] 那套 Howard Hinnant 算法），
 * 不读时区、不引 kotlinx-datetime —— 理由和 `ServerTime.kt` 一样：
 * 服务端只按北京时间出数，跟着设备时区走反而会差一天。
 */
fun lastWeekPeriod(nowSec: Long): WeeklyPeriod {
    // 先挪到北京时间，再按"天"取整：同一时刻在 UTC 是 11-10 03:00、在北京是 11-10 11:00，
    // 直接拿 epoch / 86400 会把周几算错（东八区 0-8 点都落在 UTC 的前一天）
    val localDays = Math.floorDiv(nowSec + SERVER_UTC_OFFSET_SECONDS, SECONDS_PER_DAY)

    // 1970-01-01 是周四。以周日为 0 起点：周四 = 4
    val dayOfWeek = Math.floorMod(localDays + 4, 7L).toInt() // 0=周日, 1=周一 … 6=周六
    val daysToLastMonday = if (dayOfWeek == 0) 6 else dayOfWeek - 1

    val lastMondayDays = localDays - daysToLastMonday - 7
    val (mondayYear, mondayMonth, mondayDay) = civilFromDays(lastMondayDays)
    val (sundayYear, sundayMonth, sundayDay) = civilFromDays(lastMondayDays + 6)

    return WeeklyPeriod(
        dtstatdate = buildString {
            append(sundayYear)
            append(sundayMonth.toString().padStart(2, '0'))
            append(sundayDay.toString().padStart(2, '0'))
        },
        rangeLabel = "${two(mondayMonth)}.${two(mondayDay)} - ${two(sundayMonth)}.${two(sundayDay)}",
        weekIndex = weekIndexOf(lastMondayDays, mondayYear),
    )
}

/**
 * 这一周的序号：**从 1 月 1 日起每 7 天算一周**，不是 ISO 周号。
 *
 * 用户给的口径是「11.02-11.08 是第 44 周」：
 * - 11.02 是 2026 年第 306 天 ⇒ `(306-1)/7 + 1 = 44` ✅
 * - ISO 8601 那一周是第 45 周（它按"含 1 月 4 日的那一周"起算），对不上。
 *
 * 所以这里用朴素的"日历年除 7"：第 1 周是 1.1~1.7，2026 年最后一周是第 53 周
 * （12.31 是第 365 天）。跨年那一周（比如 2025.12.22~12.28）算的是 2025 年的第 51 周，
 * 和 `rangeLabel` 上的年份一致（那个区间本来也落在去年）。
 */
private fun weekIndexOf(mondayDays: Long, mondayYear: Int): Int {
    val dayOfYear = (mondayDays - daysFromCivil(mondayYear, 1, 1) + 1).toInt()
    return (dayOfYear - 1) / 7 + 1
}

private fun two(value: Int): String = value.toString().padStart(2, '0')

/**
 * 秒 → 「x.x 小时」/「x 小时 y 分」。
 *
 * 周报里有两处时长：概览是"上周总共玩了多久"（H5 用 `(s/3600).toFixed(1)`），
 * 单张地图是"这张图打了多久"（H5 用"x小时y分钟"）。两种都在这一个函数里，
 * 靠 [compact] 区分，免得两个页面各写一份、四舍五入规则还不一样。
 *
 * ⚠️ 不能用 `String.format("%.1f")`：那会跟设备 Locale 走，
 * 某些语言把小数点渲染成逗号。见 `ui/format/Format.kt` 的说明。
 */
fun formatWeeklyHours(seconds: Long, compact: Boolean = true): String {
    if (seconds <= 0) return "0 小时"
    if (compact) {
        val tenths = (seconds * 10 + 1800) / 3600 // 四舍五入到 0.1 小时
        return "${tenths / 10}.${tenths % 10} 小时"
    }
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    return when {
        hours > 0 && minutes > 0 -> "$hours 小时 $minutes 分"
        hours > 0 -> "$hours 小时"
        minutes > 0 -> "$minutes 分"
        else -> "不到 1 分"
    }
}

/** 秒 → `12分34秒`（最快通关那种要精确到秒的地方）。 */
fun formatWeeklyDuration(seconds: Long): String {
    if (seconds <= 0) return "—"
    val minutes = seconds / 60
    val rest = seconds % 60
    return when {
        minutes > 0 -> "${minutes}分${two(rest.toInt())}秒"
        else -> "${rest}秒"
    }
}

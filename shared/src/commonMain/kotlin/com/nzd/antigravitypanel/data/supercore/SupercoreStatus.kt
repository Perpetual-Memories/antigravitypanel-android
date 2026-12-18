package com.nzd.antigravitypanel.data.supercore

import com.nzd.antigravitypanel.util.currentEpochSeconds
import com.nzd.antigravitypanel.util.serverDateKey
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * 超核活动此刻的状态。
 *
 * 和另三块签到一样，**只放能从服务端确认的数字**：
 * - [points] 是「当前积分」，抽一次扣 5；
 * - [signClaimed] / [signTotal] 是 9 天签到里已领 / 总共；
 * - [drawsRemain] 是抽奖还能抽几次（服务端按 27 次封顶）；
 * - [signedToday] 是**本机确认过**的"今天签过到"——服务端没有单独的签到 flow，
 *   签到就是领当天的奖励，所以这个结论只能由"今天这次领取成功"推出来。
 * - [settledToday] 是"今天这一轮领取 / 抽奖已经跑完了"。签到天数打满之后
 *   [signedToday] 永远推不出来，概览那行改看这个值。
 */
data class SupercoreStatus(
    val points: Int? = null,
    val pointsTotal: Int? = null,
    /** 「累计已签到 N 天」（新版活动的 `balance` flow；老一期没有这个 flow，保持 null）。 */
    val signDays: Int? = null,
    val signClaimed: Int = 0,
    val signTotal: Int = 0,
    val tasksClaimed: Int = 0,
    val tasksTotal: Int = 0,
    val drawsRemain: Int? = null,
    val drawsTotal: Int? = null,
    val signedToday: Boolean = false,
    /**
     * 今天这一轮「领积分 + 抽奖」已经跑完（没被拒、也没有可领的剩着）。
     *
     * 和 [signedToday] 一样**按天有效**，跨天由 [toStatus] 收走。
     * 为什么需要它：签到天数打满之后服务端不再下发签到 flow，[signedToday] 永远是
     * false，这时候"今天办完了没"只能由"这一轮自动跑完整跑过"来回答。
     */
    val settledToday: Boolean = false,
    /** 活动还没到开始时间（服务端 40006）。 */
    val notStarted: Boolean = false,
    /**
     * 这一期活动**已经结束**（服务端 `ret=40004` + 「活动已结束」）。
     *
     * 和 [notStarted] 相反的一头：不是"还没开"，是"已经没了"。它按"期"成立，
     * 所以概览那张卡据此整行收起（2026-12-03 用户要求），跨天也不该自己翻回来。
     * 重新导入凭证 / 换活动网址、或换一期之后由刷新重新判定。
     */
    val ended: Boolean = false,
    /** 服务端那句原文，比如「活动将于11月3日00:00开启」。 */
    val message: String = "",
    /** 缓存不是今天写的。 */
    val stale: Boolean = false,
    val savedAtSec: Long = 0,
) {
    val tasksDone: Boolean get() = tasksTotal == 0 || tasksClaimed >= tasksTotal

    /**
     * 这一期的签到天数**全部领完**（比如 9/9）。
     *
     * 到了这一步，服务端就不会再给任何可领的签到 flow 了 —— 所以"今天签没签到"
     * 这件事从根本上不存在了（[signedToday] 只由"这一轮领到了签到奖励"推出来，
     * 领不到就永远是 false）。判断当天进度时必须以这个值为准，否则会出现
     * "签到 9/9 却一直显示没签到"这种假待办。
     */
    val signDone: Boolean get() = signTotal > 0 && signClaimed >= signTotal

    /** 这一期的抽奖次数用光了（`drawsRemain == 0`；null = 还不知道）。 */
    val drawsDone: Boolean get() = drawsRemain == 0

    /**
     * **当期活动已完成**：签到打满 + 任务积分领完 + 抽奖次数用光。
     *
     * 三个都到顶之后这一期就没事可做了，概览那行不再看「今天签没签到」，
     * 一直保持打勾（文案换成「当期活动已完成」），直到出现新一期
     * （签到/抽奖计数被服务端重置，或者用户重新导入 HAR / 凭证）。
     */
    val periodComplete: Boolean get() = signDone && tasksDone && drawsDone
}

/** 落盘的今日状态。`signedToday` 只在同一天有效，由 [toStatus] 判掉。 */
@Serializable
data class SupercoreCache(
    val points: Int? = null,
    val pointsTotal: Int? = null,
    /** 累计已签到天数；期内累计值，跨天保留。 */
    val signDays: Int? = null,
    val signClaimed: Int = 0,
    val signTotal: Int = 0,
    val tasksClaimed: Int = 0,
    val tasksTotal: Int = 0,
    val drawsRemain: Int? = null,
    val drawsTotal: Int? = null,
    val signedToday: Boolean = false,
    /** 今天这一轮「领积分 + 抽奖」跑完了，见 [SupercoreStatus.settledToday]。 */
    val settledToday: Boolean = false,
    val notStarted: Boolean = false,
    /** 这一期活动已经结束（40004），见 [SupercoreStatus.ended]。 */
    val ended: Boolean = false,
    val message: String = "",
    val savedAtSec: Long = 0,
)

object SupercoreCacheCodec {
    private val Json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
    }

    fun encode(cache: SupercoreCache): String = Json.encodeToString(cache)

    fun decode(raw: String): SupercoreCache? =
        runCatching { Json.decodeFromString<SupercoreCache>(raw) }.getOrNull()
}

fun SupercoreStatus.toCache(nowSec: Long): SupercoreCache = SupercoreCache(
    points = points,
    pointsTotal = pointsTotal,
    signDays = signDays,
    signClaimed = signClaimed,
    signTotal = signTotal,
    tasksClaimed = tasksClaimed,
    tasksTotal = tasksTotal,
    drawsRemain = drawsRemain,
    drawsTotal = drawsTotal,
    signedToday = signedToday,
    settledToday = settledToday,
    notStarted = notStarted,
    ended = ended,
    message = message,
    savedAtSec = nowSec,
)

/**
 * 缓存 → 展示模型。
 *
 * ⚠️ 跨天只把 [SupercoreStatus.signedToday] / [SupercoreStatus.settledToday] 收走，
 * **积分和累计签到天数留着**：它们是活动期内的累计值，昨天写的今天照样成立。
 * 收走这两个是因为它们是唯二按天重置的事。
 */
fun SupercoreCache.toStatus(nowSec: Long = currentEpochSeconds()): SupercoreStatus {
    val stale = savedAtSec > 0 && serverDateKey(savedAtSec) != serverDateKey(nowSec)
    return SupercoreStatus(
        points = points,
        pointsTotal = pointsTotal,
        signDays = signDays,
        signClaimed = signClaimed,
        signTotal = signTotal,
        tasksClaimed = tasksClaimed,
        tasksTotal = tasksTotal,
        drawsRemain = drawsRemain,
        drawsTotal = drawsTotal,
        signedToday = signedToday && !stale,
        settledToday = settledToday && !stale,
        notStarted = notStarted,
        // 活动结束是按"期"的事实，不是当天结论，跨天照样成立
        ended = ended,
        message = message,
        stale = stale,
        savedAtSec = savedAtSec,
    )
}

/**
 * 官方「领奖记录」里的一条。
 *
 * 数据来自 `GetCeibaGiftRecord`，**不再本地记账**：换设备、在网页领的、
 * 以前领的，都能看到同一份。`giftTime` 直接用服务端的 `yyyy-MM-dd HH:mm:ss`。
 */
data class SupercoreGiftRecord(
    val giftName: String = "",
    val giftTime: String = "",
    val realGift: Boolean = false,
)

/** 一页领奖记录。 */
data class SupercoreGiftRecordPage(
    val records: List<SupercoreGiftRecord> = emptyList(),
    val total: Int = 0,
)

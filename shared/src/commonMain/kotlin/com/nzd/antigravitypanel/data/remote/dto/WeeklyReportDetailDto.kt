package com.nzd.antigravitypanel.data.remote.dto

import com.nzd.antigravitypanel.data.remote.LenientInt
import com.nzd.antigravitypanel.data.remote.LenientLong
import com.nzd.antigravitypanel.domain.difficultyDisplayName
import com.nzd.antigravitypanel.util.percentDecoded
import kotlinx.serialization.Serializable

/**
 * 周报那三个 method 的返回体（`weekly.report.overview` / `huntGame` / `towerGame`）。
 *
 * 夹具来源：2026-11-10 小程序周报页（`nzm.qq.com/cp/a20260201nzzb/`）抓包。
 * 三个 method 的形状彼此差得很远 —— 猎场是驼峰、塔防是蛇形，别想当然合并。
 *
 * 数字一律走 Lenient 系列：这套接口和 `center.user.game.list` 出自同一批服务端，
 * 已经见过「数字给字符串」「没数据时给空串」两种毛病，一条脏字段不该让整页炸掉。
 */

/** 周报 · 数据概览。 */
@Serializable
data class WeeklyOverviewDto(
    /** 上周总游戏时长，**秒**。官方 H5 除以 3600 后保留 1 位。 */
    @Serializable(with = LenientLong::class)
    val onlineTime: Long = 0,
    @Serializable(with = LenientInt::class)
    val huntGameCount: Int = 0,
    @Serializable(with = LenientInt::class)
    val towerGameCount: Int = 0,
    @Serializable(with = LenientInt::class)
    val rankGameCount: Int = 0,
    /** 上周开始时的赛季等级。 */
    @Serializable(with = LenientInt::class)
    val seasonStartLevel: Int = 0,
    /** 上周结束时的赛季等级。 */
    @Serializable(with = LenientInt::class)
    val seasonEndLevel: Int = 0,
    /** percent-encoded，展示前走 [percentDecoded]。 */
    val nickname: String = "",
    /** percent-encoded 的头像 URL。 */
    val avatar: String = "",
) {
    /** 三个模式加起来的总场次。H5 用它判断"上周到底打没打"。 */
    val totalGames: Int get() = huntGameCount + towerGameCount + rankGameCount

    val displayNickname: String get() = nickname.percentDecoded()

    val displayAvatar: String get() = avatar.percentDecoded()
}

/** 周报 · 猎场。 */
@Serializable
data class WeeklyHuntDto(
    @Serializable(with = LenientInt::class)
    val huntGameCount: Int = 0,
    @Serializable(with = LenientInt::class)
    val huntPassCount: Int = 0,
    /** 秒。 */
    @Serializable(with = LenientLong::class)
    val huntOnlineTime: Long = 0,
    /** 一场没打时整个字段不出现。 */
    val favoriteMap: WeeklyHuntMapDto? = null,
    /**
     * 上周用过的武器，服务端**不保证有序** —— 官方 H5 自己按 `useTime` 倒序取前 3。
     * 这里也照做，见 [topWeapons]。
     */
    val frequentWeapons: List<WeeklyWeaponDto> = emptyList(),
) {
    /** 时长占比用的前三把（按时长倒序）。 */
    val topWeapons: List<WeeklyWeaponDto>
        get() = frequentWeapons.sortedByDescending { it.useTime }.take(3)
}

/**
 * 猎场里那张"最爱地图"。
 *
 * ⚠️ 字段名是塔防那套（`tower*`）—— 服务端复用了同一张表，不是笔误。
 */
@Serializable
data class WeeklyHuntMapDto(
    @Serializable(with = LenientInt::class)
    val mapId: Int = 0,
    @Serializable(with = LenientInt::class)
    val iDungeonID: Int = 0,
    val dungeonName: String = "",
    /** 形如 `折磨I` / `肉鸽II`，展示前走 [weeklyModeLabel]。 */
    val subModeType: String = "",
    /** 进入该副本的次数。 */
    @Serializable(with = LenientInt::class)
    val towerTotalNum: Int = 0,
    /** 通关次数。 */
    @Serializable(with = LenientInt::class)
    val towerWinNum: Int = 0,
    /** 该副本总耗时，秒。 */
    @Serializable(with = LenientLong::class)
    val towerTotalGametime: Long = 0,
    /** 最快通关，秒。 */
    @Serializable(with = LenientLong::class)
    val towerMinGametime: Long = 0,
)

/** 周报 · 塔防。 */
@Serializable
data class WeeklyTowerDto(
    @Serializable(with = LenientInt::class)
    val towerGameCount: Int = 0,
    @Serializable(with = LenientInt::class)
    val tower_win_num: Int = 0,
    /** 秒。 */
    @Serializable(with = LenientLong::class)
    val tower_total_gametime: Long = 0,
    /** 上周一共放了多少个陷阱（H5 用它算"能铺满几个空间站"，200 个一个）。 */
    @Serializable(with = LenientInt::class)
    val tower_total_placecount: Int = 0,
    val favoriteMap: WeeklyTowerMapDto? = null,
    /** 部署最多的陷阱，服务端给几条就画几条（H5 最多画 4 个）。 */
    val top4Traps: List<WeeklyTrapDto> = emptyList(),
)

/**
 * 塔防里那张"最爱地图"。
 *
 * 和 [WeeklyHuntMapDto] 是两个形状：这里用 `max_num_tower_*`，而且**没有**
 * `subModeType`（塔防不按难度分副本）。
 */
@Serializable
data class WeeklyTowerMapDto(
    @Serializable(with = LenientInt::class)
    val mapId: Int = 0,
    @Serializable(with = LenientInt::class)
    val iDungeonID: Int = 0,
    val dungeonName: String = "",
    @Serializable(with = LenientInt::class)
    val max_num_tower_total_num: Int = 0,
    @Serializable(with = LenientInt::class)
    val max_num_tower_win_num: Int = 0,
    @Serializable(with = LenientLong::class)
    val max_num_tower_total_gametime: Long = 0,
    @Serializable(with = LenientLong::class)
    val max_num_tower_min_gametime: Long = 0,
)

/** 一把常用主武器。 */
@Serializable
data class WeeklyWeaponDto(
    @Serializable(with = LenientLong::class)
    val weaponID: Long = 0,
    /** 使用时长，秒 —— H5 也拿它当排序键。 */
    @Serializable(with = LenientLong::class)
    val useTime: Long = 0,
    val weaponName: String = "",
    val weaponPic: String = "",
    @Serializable(with = LenientInt::class)
    val quality: Int = 0,
)

/** 一个部署最多的陷阱。 */
@Serializable
data class WeeklyTrapDto(
    val icon: String = "",
    val trapName: String = "",
    @Serializable(with = LenientInt::class)
    val placecount: Int = 0,
)

/**
 * 周报 · 收获（`weekly.report.itemInfo`）。
 *
 * 三块内容装在一个 method 里：开箱数、四把传说武器的碎片进度、本周的传说掉落。
 */
@Serializable
data class WeeklyItemInfoDto(
    /** 本周打开的钛金宝箱数。 */
    @Serializable(with = LenientInt::class)
    val icount: Int = 0,
    /** 服务端给几条画几条（抓包里 4 条），H5 也是取前 4。 */
    val fragmentProgress: List<WeeklyFragmentDto> = emptyList(),
    /** 本周的传说掉落（可能为空）。 */
    val legendDrops: List<WeeklyLegendDropDto> = emptyList(),
)

/**
 * 一把武器的碎片进度。
 *
 * ⚠️ 这两个字段的语义**和字段名暗示的不一样**，按抓包核对过（2026-11-10）：
 * 四条数据的 `startCount` 是 110 / 103 / 127 / 114，`endCount` 是 3 / 1 / 1 / 0。
 * 如果把 `endCount` 当成"周末累计"，那就成了"110 片掉到 3 片"，不可能；
 * 唯一自洽的读法是 **`startCount` = 累计碎片数、`endCount` = 本周新增**。
 *
 * 官方 H5 是按"startCount → endCount"和 `endCount/requireCount` 画进度条的，
 * 于是页面上会出现「110 → 3」配 3% 的进度条 —— 那是它读错了这份数据，别照抄。
 * 这里只展示「累计 N 片 · 本周 +M」，不画进度条：累计都过 100 了，画满也没信息量。
 */
@Serializable
data class WeeklyFragmentDto(
    /** 累计碎片数。 */
    @Serializable(with = LenientInt::class)
    val startCount: Int = 0,
    /** 本周新增。 */
    @Serializable(with = LenientInt::class)
    val endCount: Int = 0,
    /** 解锁所需数量（抓包里都是 100）。 */
    @Serializable(with = LenientInt::class)
    val requireCount: Int = 0,
    @Serializable(with = LenientLong::class)
    val weaponID: Long = 0,
    val weaponName: String = "",
    val weaponPic: String = "",
    @Serializable(with = LenientInt::class)
    val weaponQuality: Int = 0,
)

/** 一件传说掉落。字段和 `season.report.goldenItems` 基本一致，但这里是"本周"口径。 */
@Serializable
data class WeeklyLegendDropDto(
    @Serializable(with = LenientLong::class)
    val weaponID: Long = 0,
    val weaponName: String = "",
    val weaponPic: String = "",
    @Serializable(with = LenientInt::class)
    val weaponQuality: Int = 0,
    /** 服务端已按东八区格式化好，直接展示。 */
    val dropTime: String = "",
    @Serializable(with = LenientInt::class)
    val dungeonID: Int = 0,
    @Serializable(with = LenientInt::class)
    val mapID: Int = 0,
    val dungeonName: String = "",
    val subModeType: String = "",
)

/** 周报 · 关键词与彩蛋（`weekly.report.easterEggAndKeyword`）。 */
@Serializable
data class WeeklyKeywordDto(
    /** 形如 `欧皇附体` / `我爱玩逆战`，可能为空串。 */
    val keyword: String = "",
    /** 本周触发的彩蛋，服务端给几条算几条。 */
    val easter_eggs: List<WeeklyEasterEggDto> = emptyList(),
)

/** 一条彩蛋。`title` 是短标签（如「僵尸克星」），`description` 是一句话。 */
@Serializable
data class WeeklyEasterEggDto(
    val title: String = "",
    val description: String = "",
)

/**
 * 周报 · 最佳搭档（`weekly.report.bestPartner`）。
 *
 * ⚠️ 上周没有一起打过本时服务端回的是 `data: null`（不是空对象），
 * 所以外层必须按可空收 —— 见 [WeeklyPartnerDto] 的调用方。
 */
@Serializable
data class WeeklyPartnerDto(
    /** 一起打了多少局。0 表示没有搭档，页面就不摆这块。 */
    @Serializable(with = LenientInt::class)
    val gameCountWithPartner: Int = 0,
    /** 上周总对局数（分母）。 */
    @Serializable(with = LenientInt::class)
    val gameCount: Int = 0,
    /** 一起玩的时间，秒。 */
    @Serializable(with = LenientLong::class)
    val gameTimeWithPartner: Long = 0,
    /** 上周总时长，秒（分母）。 */
    @Serializable(with = LenientLong::class)
    val onlineTime: Long = 0,
    /** percent-encoded，展示前走 [percentDecoded]。 */
    val partnerNickname: String = "",
    val partnerAvatar: String = "",
) {
    val displayNickname: String get() = partnerNickname.percentDecoded()

    val displayAvatar: String get() = partnerAvatar.percentDecoded()

    /**
     * 组队时长，小时（向上取整，和 H5 的 `Math.ceil` 一致）。
     *
     * 百分比不在这里算：`formatPercent` 在分母为 0 时会给出「—」，
     * 而这里算成 0% 会被读成"跟你一局没打"，那是另一个意思。
     */
    val teamHours: Int
        get() = if (gameTimeWithPartner <= 0) 0 else ((gameTimeWithPartner + 3599) / 3600).toInt()

    /**
     * H5 按组队局数给的称号，每档两个词里**随机**挑一个。
     * 这里固定取每档第一个 —— 同一份数据每次打开文案不一致，读起来像 bug。
     */
    val keyword: String
        get() = when {
            gameCountWithPartner >= 41 -> "生死与共"
            gameCountWithPartner >= 21 -> "形影相随"
            gameCountWithPartner >= 11 -> "渐入佳境"
            gameCountWithPartner >= 1 -> "一见如故"
            else -> ""
        }
}


/**
 * 难度名的展示口径：`肉鸽` → `超限`，`折磨I`/`折磨Ⅴ` 一律折成 `折磨`。
 *
 * 两条规则来路不同，别合并成一条 `startsWith`：
 * - `肉鸽` 改名成 `超限` 是官方 H5 自己做的（`act.js` 里 `.replace(/肉鸽/g,'超限')`）；
 * - 折磨的归一化交给全项目统一的 [difficultyDisplayName]（`GameModes.kt`）。
 *
 * ⚠️ 官方 H5 那个正则写的是 **Unicode 罗马数字** `[ⅠⅡⅢⅣⅤ]`，但接口实际下发的是
 * **ASCII 的 `折磨I`**（抓包码点 `0x49`），所以它今天其实没折掉，页面上是「折磨I」。
 * 我们按项目内的口径折成「折磨」—— 同一个 app 里别出现两种写法。
 */
fun weeklyModeLabel(subModeType: String): String {
    if (subModeType.isBlank()) return ""
    return difficultyDisplayName(subModeType.replace("肉鸽", "超限"))
}

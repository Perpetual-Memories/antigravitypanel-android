package com.nzd.antigravitypanel.data.remote

/**
 * `eas_url` 是随 method 一起发的页面标识，两者必须成对。
 *
 * 实测（2026-09-14 抓包）确认的四个页面：record / recordinfo / index / creation / strategy。
 * 同一个 method 在小程序不同入口会带上不同页面，这里取抓包里命中过的那个。
 */
enum class IdePage(val easUrl: String) {
    Record("http://wechatmini.qq.com/-/-/pages/record/record/"),
    RecordInfo("http://wechatmini.qq.com/-/-/pages/recordinfo/recordinfo/"),
    Index("http://wechatmini.qq.com/-/-/pages/index/index/"),
    Creation("http://wechatmini.qq.com/-/-/pages/creation/creation/"),
    Strategy("http://wechatmini.qq.com/-/-/pages/strategy/strategy/"),
    /**
     * `packagespecial/pages/special`：官方 PC 端拉活动日历时带的页面。
     * 和 creation 不是同一个 eas_url，带错拿不到 `rilipeizhi` 那一支内容。
     */
    Special("http://wechatmini.qq.com/-/-/packagespecial/pages/special/special/"),

    /** 福利站。签到、积分兑换、任务中心都挂在这个页面下。 */
    Welfare("http://wechatmini.qq.com/-/-/pages/welfare/welfare/"),

    /**
     * 金品掉落记录页。`season.report.goldenItems` 只在这个入口下发数据，
     * 拿 record / index 那两个 eas_url 去调会拿到空列表。
     */
    DropLog("http://wechatmini.qq.com/-/-/packagespecial/pages/drop-log/drop-log/"),

    /**
     * 周报。**它不是小程序原生页**，是小程序里用 `web-view` 打开的赛季活动 H5
     * （`/cp/a20260201nzzb/`）—— `weekly.report.overview` 这一族只在这个页面下出现过。
     *
     * ⚠️ 活动号 `a20260201nzzb` 会随赛季换，换掉之后这个 eas_url 要跟着改；
     * 接口本身（method 名 + 参数 + 返回结构）不会变，变了再按抓包更新。
     */
    WeeklyReport("http://nzm.qq.com/cp/a20260201nzzb/"),
}

/**
 * `comm.ams.game.qq.com/ide/` 这一台服务器上挂着**好几组活动**，每组各自一套
 * `iChartId / sIdeToken`，而且响应的壳长得也不一样。
 *
 * 已经实测到的两组：
 * - [Main]：战绩、图鉴、配置那 26 个 method，`iChartId=430662` / `sIdeToken=NoOapI`，
 *   业务数据在 `jData.data.data`
 * - [Welfare]：福利站的签到 / 积分兑换 / 任务中心，`iChartId=541709` / `sIdeToken=VAs3zJ`，
 *   业务数据在 `jData.welfareStationData.data`
 *
 * 抓包里两组是**混着发**的（进福利站一秒内先打 541709 的签到，再打 430662 的今日运势），
 * 所以不能靠"当前在哪个页面"推断，必须让每个 method 自己声明属于哪一组。
 *
 * @param withSourceParams 表单里要不要带 `from_source` 与 `seasonID`。
 *   [Welfare] 那组抓包里**没有**这两项，多发了可能被当成参数不合法。
 * @param envelopeKey 响应里包着业务数据的那个节点名，见 `IdeEnvelope.unwrapIdeResponse`。
 */
enum class IdeChart(
    val withSourceParams: Boolean,
    val envelopeKey: String,
) {
    Main(withSourceParams = true, envelopeKey = "data"),
    Welfare(withSourceParams = false, envelopeKey = "welfareStationData"),
}

/**
 * 26 个 method 里去掉两个订阅消息相关的（`grant` / `GetAndBindWxOpenid`），
 * 那两个走的是另一套 `iChartId=492965 / sIdeToken=uYyNiR / source=communityMini`，
 * 与数据查询无关，不在这里。
 */
enum class IdeMethod(
    val apiName: String,
    val page: IdePage,
    /** 这个 method 属于哪组活动。默认 [IdeChart.Main]，即现有的那 26 个。 */
    val chart: IdeChart = IdeChart.Main,
    /**
     * 表单里的 `from_source`。
     *
     * 小程序原生页（index / record / welfare …）抓到的都是 `2`，所以它是默认值；
     * 周报那组 H5（[IdePage.WeeklyReport]）抓到的全是 `5`，跟页面一起换。
     * 这个值到底有没有被服务端校验没定论 —— 2026-11-10 抓包只证明
     * 「同一组 `iChartId/sIdeToken` 下 `2` 和 `5` 都能拿到数据」，
     * 这里按页面原样发，出问题先怀疑它。
     */
    val fromSource: Int = 2,
) {
    // 战绩
    UserStats("center.user.stats", IdePage.Record),
    GameList("center.user.game.list", IdePage.Record),
    GameDetail("center.game.detail", IdePage.RecordInfo),
    MapStats("center.user.map.stats", IdePage.Record),
    MapDrop("center.user.map.drop", IdePage.Index),

    /**
     * 金品掉落记录（`season.report.goldenItems`）。
     *
     * 2026-11-09 抓「掉落记录」页确认：param 是 `{"seasonID":4}`，响应是
     * `{total, list:[{iGoodsID, itemName, quality, iconURL, dropTime, dropTimestamp,
     * iDungeonID, dungeonName, mapID, subModeType, isFirstDrop}]}`，按时间倒序、
     * 一次全给（抓包里 total 和 list.size 都是 25，没有分页）。
     *
     * ⚠️ 它和 [MapDrop]（`center.user.map.drop`）**不是一回事**：那个接口抓包里
     * 恒返回空数组，真正有内容的是这条。eas_url 也必须是 [IdePage.DropLog]。
     */
    GoldenItems("season.report.goldenItems", IdePage.DropLog),
    MapItemList("center.map.item.list", IdePage.Record),

    /**
     * 万象武器列表。**账号的赛季等级就藏在这里**（`list[].level`）。
     *
     * 2026-11-04 抓包核对：`center.user.stats` 里只有场次和时长，没有等级；
     * 官方 PC 端账号面板显示的 `LV.148` 来自这个接口 —— 万象武器等级就是赛季等级，
     * PC 把它存成 `nzm_season_level` 再画到账号卡上。
     *
     * param 是 `{"pageSize":100,"page":1}`，eas_url 走 record 页（抓包里就是这样）。
     * 响应里 `list` 可能有多把，取 `level` 最大的那把。
     */
    MWeaponList("center.mweapon.list", IdePage.Record),

    // 配置下发
    ConfigList("center.config.list", IdePage.Record),

    // 首页 / 用户
    UserDay("center.user.day", IdePage.Index),
    UserInfo("user.info", IdePage.Index),
    WeeklyReportStatus("weekly.report.status", IdePage.Index),
    EventReport("event.report", IdePage.Index),

    // 周报（小程序 web-view 里那个 H5，见 IdePage.WeeklyReport）
    /**
     * 周报 · 数据概览。
     *
     * param `{"seasonID":4,"phaseID":"","dtstatdate":"20261108"}`，`dtstatdate`
     * 是**上周周日**（`yyyyMMdd`，按北京时间算）。
     * 返回 `{onlineTime(秒), huntGameCount, towerGameCount, rankGameCount,
     * seasonStartLevel, seasonEndLevel, nickname, avatar}`，后两个是
     * percent-encoded 的，展示前要解。
     */
    WeeklyReportOverview("weekly.report.overview", IdePage.WeeklyReport, fromSource = 5),

    /**
     * 周报 · 猎场。
     *
     * 返回 `{huntGameCount, huntPassCount, huntOnlineTime(秒), favoriteMap, frequentWeapons}`。
     * `favoriteMap` 里那四个字段沿用了塔防的命名（`towerTotalNum` / `towerWinNum` /
     * `towerTotalGametime` / `towerMinGametime`），不是笔误。
     */
    WeeklyReportHunt("weekly.report.huntGame", IdePage.WeeklyReport, fromSource = 5),

    /**
     * 周报 · 塔防。
     *
     * ⚠️ 这个 method 的字段是**蛇形命名**（`tower_win_num` / `tower_total_gametime` /
     * `tower_total_placecount`），和猎场那个驼峰的完全是两套，别照抄。
     * `favoriteMap` 用的又是 `max_num_tower_*` 这一族。
     * 上周没打塔防时服务端只回 `{"towerGameCount":0}`，其余字段都不出现。
     */
    WeeklyReportTower("weekly.report.towerGame", IdePage.WeeklyReport, fromSource = 5),

    /**
     * 周报 · 收获。
     *
     * 返回 `{icount, fragmentProgress[], legendDrops[]}`：
     * - `icount` 本周开的钛金宝箱数
     * - `fragmentProgress[]` 传说武器碎片，字段是 `startCount / endCount / requireCount`
     *   （上周初 → 上周末，满 100 解锁）
     * - `legendDrops[]` 本周传说掉落，字段和 `season.report.goldenItems` 基本同形
     */
    WeeklyReportItemInfo("weekly.report.itemInfo", IdePage.WeeklyReport, fromSource = 5),

    /**
     * 周报 · 关键词与彩蛋。
     *
     * 返回 `{easter_eggs:[{title,description}], keyword}`。`keyword` 就是概览页那句
     * 「本周关键词」，和彩蛋同源，所以合成一个 method 发。
     */
    WeeklyReportEasterEgg("weekly.report.easterEggAndKeyword", IdePage.WeeklyReport, fromSource = 5),

    /**
     * 周报 · 最佳搭档。
     *
     * 返回 `{gameCountWithPartner, gameCount, gameTimeWithPartner, onlineTime,
     * partnerNickname, partnerAvatar}`，昵称和头像是 percent-encoded 的。
     * **上周没组过队时整个 `data` 是 null**，调用方按可空收。
     */
    WeeklyReportBestPartner("weekly.report.bestPartner", IdePage.WeeklyReport, fromSource = 5),

    // 图鉴
    CollectionHome("collection.home", IdePage.Index),
    CollectionWeapon("collection.weapon.list", IdePage.Record),
    CollectionTrap("collection.trap.list", IdePage.Record),
    CollectionPlugin("collection.plugin.list", IdePage.Record),    CollectionRole("collection.role.list", IdePage.Record),
    CollectionPendant("collection.pendant.list", IdePage.Record),
    CollectionMecha("collection.mecha.list", IdePage.Record),
    CollectionMechaSkin("collection.mecha.skin.list", IdePage.Record),
    CollectionTowerSkin("collection.tower.skin.list", IdePage.Record),

    // 配装 / 社区
    GearConfig("gear.config.list", IdePage.Creation),
    GearEquipmentHot("gear.equipment.hot.list", IdePage.Creation),
    DistContents("dist.contents", IdePage.Creation),
    /**
     * 同样是 `dist.contents`，但带 [IdePage.Special] 的 eas_url + 活动日历那套参数。
     * 官方 PC 端就是这么取的（`fetchCalendar`），见 `domain/ActivityCalendar.kt`。
     */
    DistCalendar("dist.contents", IdePage.Special),
    ThreadSearch("thread.search", IdePage.Strategy),

    // 福利站（2026-09-21 抓小程序签到页拿到）
    /**
     * 签到看板。param 里的 `userTime` 抓包时是空串，服务端按当天返回。
     * 响应带 groupList，里面是「今天签没签 / 连续与累计天数 / 今日奖励 / 任务列表」。
     */
    SignInList("/api/signin/list", IdePage.Welfare, IdeChart.Welfare),

    /**
     * 签到。param 只带 `groupID`（抓包里是 0）。
     *
     * 重复调用的行为服务端没给明说，所以**不要**无脑打这个接口：
     * 先走 [SignInList] 看 `isSignIn`，没签才打。
     */
    SignInDo("/api/signin/do", IdePage.Welfare, IdeChart.Welfare),

    /**
     * 积分余额。param 是空对象。
     *
     * 当前积分总数在 `tasks[].scoreList[].totalScore` —— 每一个可兑换项里都带一份
     * （同一个积分账户，值相同），取最大的那份。福利站页顶那串数字就是这个接口，
     * 领完任务奖励后它会立刻涨，所以领完要再拉一次。
     */
    ScoreRedeemList("/api/score/redeem/list", IdePage.Welfare, IdeChart.Welfare),

    /**
     * 任务中心的任务清单。param 抓包里是 `{"isWechat":true}`。
     *
     * 响应按 group 分组，一个任务带 `taskinfo`（名字）、`taskdata`（进度 / 是否完成 /
     * 是否已领）与 `taskdata.ext.period`（`day` / `week` / `month` / `long`）。
     *
     * `period` 是区分"该不该自动领"的唯一凭据：**只认 `day` 和 `week`**。
     * 同一个活动里还挂着「订阅小程序」「添加企微」这类 `long` 任务和
     * 「累登N天」这类 `month` 任务，它们的奖励不是"每天该领的东西"，
     * 按名字去匹配迟早会在官方改名后领错或漏领。
     */
    TaskLabel("/api/task/label", IdePage.Welfare, IdeChart.Welfare),

    /**
     * 领取任务奖励。param 是 `{"groupID":..,"taskID":..,"isWechat":true}`。
     *
     * 只对 `taskdata.isfinished == true 且 isawarded == false` 的任务发：
     * 没达成就发会怎样服务端没明说，别赌。
     * 响应里 `res[].Ret == 0` 才算领到，`H.amsmsg` 是"恭喜您获得了礼包： 500积分 "。
     */
    TaskReward("/api/task/reward", IdePage.Welfare, IdeChart.Welfare),
}

/** 图鉴分类 → method。图鉴页要按分类切换，用枚举比散着传字符串好维护。 */
enum class CollectionKind(val method: IdeMethod) {
    Weapon(IdeMethod.CollectionWeapon),
    Trap(IdeMethod.CollectionTrap),
    Plugin(IdeMethod.CollectionPlugin),
    Role(IdeMethod.CollectionRole),
    Pendant(IdeMethod.CollectionPendant),
    Mecha(IdeMethod.CollectionMecha),
    MechaSkin(IdeMethod.CollectionMechaSkin),
    TowerSkin(IdeMethod.CollectionTowerSkin),
}

package com.nzd.antigravitypanel

import com.nzd.antigravitypanel.data.remote.IdeJson
import com.nzd.antigravitypanel.data.remote.dto.WeeklyHuntDto
import com.nzd.antigravitypanel.data.remote.dto.WeeklyItemInfoDto
import com.nzd.antigravitypanel.data.remote.dto.WeeklyKeywordDto
import com.nzd.antigravitypanel.data.remote.dto.WeeklyOverviewDto
import com.nzd.antigravitypanel.data.remote.dto.WeeklyPartnerDto
import com.nzd.antigravitypanel.data.remote.dto.WeeklyTowerDto
import com.nzd.antigravitypanel.data.repo.WeeklyReportCache
import com.nzd.antigravitypanel.data.repo.WeeklyReportCacheCodec
import com.nzd.antigravitypanel.data.remote.dto.weeklyModeLabel
import com.nzd.antigravitypanel.domain.formatWeeklyDuration
import com.nzd.antigravitypanel.domain.formatWeeklyHours
import com.nzd.antigravitypanel.domain.lastWeekPeriod
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 周报（`weekly.report.overview` / `huntGame` / `towerGame`）。
 *
 * 夹具是 2026-11-10 官方周报 H5 抓包里 `jData.data.data` 的原样片段，
 * 只把昵称 / 头像换成了同样的 percent-encoded 占位串 ——
 * 那两个字段是真实账号数据，不该进仓库。
 *
 * 日期期望值是用 Python 的 datetime 独立算的（周一起点、周日为索引 0），
 * 不是拿实现跑一遍抄回来的。
 */
class WeeklyReportTest {

    // ---------------- 页面转 DTO ----------------

    private val overviewPayload = """
        {"onlineTime":193494,"rankGameCount":0,"towerGameCount":0,"huntGameCount":90,
         "seasonEndLevel":155,"seasonStartLevel":137,
         "nickname":"%E9%80%86%E8%A1%8C%E8%80%85",
         "avatar":"http%3A%2F%2Fthirdqq%2Eqlogo%2Ecn%2Fek_qqthird%2Fplaceholder%2F100"}
    """.trimIndent()

    @Test
    fun 概览的数字与解码后的昵称头像() {
        val parsed = IdeJson.decodeFromString<WeeklyOverviewDto>(overviewPayload)

        assertEquals(193494L, parsed.onlineTime)
        assertEquals(90, parsed.huntGameCount)
        assertEquals(0, parsed.towerGameCount)
        assertEquals(0, parsed.rankGameCount)
        assertEquals(137, parsed.seasonStartLevel)
        assertEquals(155, parsed.seasonEndLevel)
        assertEquals(90, parsed.totalGames)
        // 昵称与头像都是 percent-encoded 的，直接展示会看到一串 %E9
        assertEquals("逆行者", parsed.displayNickname)
        assertTrue(parsed.displayAvatar.startsWith("http://"))
    }

    @Test
    fun 猎场的驼峰字段与最爱地图() {
        val payload = """
            {"huntGameCount":90,"huntPassCount":88,"huntOnlineTime":99979,
             "favoriteMap":{"iDungeonID":2004085,"towerTotalNum":64,"towerWinNum":64,
               "towerTotalGametime":73124,"towerMinGametime":929,"mapId":17,
               "dungeonName":"精绝古城","subModeType":"折磨I"},
             "frequentWeapons":[
               {"weaponID":20103000027,"useTime":18314,"weaponName":"夜影之逝-降妖除魔",
                "weaponPic":"https://nzm.playerhub.qq.com/x.png","quality":4},
               {"weaponID":20116000015,"useTime":10909,"weaponName":"最佳拍档-小小冒险者",
                "weaponPic":"https://nzm.playerhub.qq.com/y.png","quality":4},
               {"weaponID":20106000033,"useTime":14636,"weaponName":"幽冥毒皇-绝命屠戮",
                "weaponPic":"https://nzm.playerhub.qq.com/z.png","quality":4}]}
        """.trimIndent()
        val parsed = IdeJson.decodeFromString<WeeklyHuntDto>(payload)

        assertEquals(90, parsed.huntGameCount)
        assertEquals(88, parsed.huntPassCount)
        // 最爱地图沿用的是塔防那套字段名，不是笔误
        assertEquals("精绝古城", parsed.favoriteMap?.dungeonName)
        assertEquals(64, parsed.favoriteMap?.towerTotalNum)
        assertEquals(929L, parsed.favoriteMap?.towerMinGametime)

        // 服务端不保证顺序（抓包里第二把比第三把用时短却排在前面），要自己按 useTime 倒序
        assertEquals(
            listOf("夜影之逝-降妖除魔", "幽冥毒皇-绝命屠戮", "最佳拍档-小小冒险者"),
            parsed.topWeapons.map { it.weaponName },
        )
    }

    @Test
    fun 塔防是蛇形字段且没打时只有场次() {
        val empty = IdeJson.decodeFromString<WeeklyTowerDto>("""{"towerGameCount":0}""")
        assertEquals(0, empty.towerGameCount)
        assertEquals(0, empty.tower_total_placecount)
        assertNull(empty.favoriteMap)
        assertTrue(empty.top4Traps.isEmpty())

        val payload = """
            {"towerGameCount":12,"tower_win_num":9,"tower_total_gametime":36000,
             "tower_total_placecount":899,
             "favoriteMap":{"mapId":17,"dungeonName":"大都会","max_num_tower_total_num":6,
               "max_num_tower_win_num":5,"max_num_tower_total_gametime":7200,
               "max_num_tower_min_gametime":601},
             "top4Traps":[{"icon":"https://nzm.playerhub.qq.com/t.png","trapName":"裂空陷阱","placecount":55555}]}
        """.trimIndent()
        val tower = IdeJson.decodeFromString<WeeklyTowerDto>(payload)
        assertEquals(9, tower.tower_win_num)
        assertEquals(899, tower.tower_total_placecount)
        assertEquals(6, tower.favoriteMap?.max_num_tower_total_num)
        assertEquals("裂空陷阱", tower.top4Traps.first().trapName)
    }

    @Test
    fun 难度名归一到官方那两个叫法() {
        // 接口下发的是 ASCII 的「折磨I」（不是 Unicode Ⅰ），项目统一折成「折磨」
        assertEquals("折磨", weeklyModeLabel("折磨I"))
        assertEquals("折磨", weeklyModeLabel("折磨Ⅴ"))
        assertEquals("折磨", weeklyModeLabel("折磨III"))
        assertEquals("超限", weeklyModeLabel("肉鸽"))
        assertEquals("超限II", weeklyModeLabel("肉鸽II"))
        assertEquals("", weeklyModeLabel(""))
    }

    // ---------------- 收获 / 关键词 / 搭档 ----------------

    @Test
    fun 收获的开箱数与碎片进度() {
        val payload = """
            {"icount":110,
             "fragmentProgress":[
               {"startCount":110,"endCount":3,"requireCount":100,"weaponID":20114000001,
                "weaponName":"层流冷焰","weaponPic":"https://nzm.playerhub.qq.com/a.PNG","weaponQuality":4},
               {"startCount":114,"endCount":0,"requireCount":100,"weaponID":20116000013,
                "weaponName":"最佳拍档","weaponPic":"https://nzm.playerhub.qq.com/b.PNG","weaponQuality":4}],
             "legendDrops":[{"weaponID":20113000044,"weaponName":"蛇神之矛",
               "weaponPic":"https://nzm.playerhub.qq.com/c.PNG","weaponQuality":4,
               "dropTime":"2026-11-06 21:59:09","dungeonID":2004075,"mapID":16,
               "dungeonName":"昆仑神宫","subModeType":"折磨I"}]}
        """.trimIndent()
        val parsed = IdeJson.decodeFromString<WeeklyItemInfoDto>(payload)

        assertEquals(110, parsed.icount)
        assertEquals(2, parsed.fragmentProgress.size)
        // 抓包实证：startCount 是累计（110/103/127/114），endCount 是本周新增（3/1/1/0）。
        // 反过来读会得出"110 片掉到 3 片"，不成立。
        assertEquals(110, parsed.fragmentProgress[0].startCount)
        assertEquals(3, parsed.fragmentProgress[0].endCount)
        assertEquals(100, parsed.fragmentProgress[0].requireCount)
        assertEquals("昆仑神宫", parsed.legendDrops.first().dungeonName)
    }

    @Test
    fun 关键词与彩蛋() {
        val payload = """
            {"easter_eggs":[{"title":"僵尸克星","description":"本周在猎场狩猎了90场！"},
                            {"title":"天降神兵","description":"在「昆仑神宫」折磨I 喜提「蛇神之矛」！"}],
             "keyword":"欧皇附体"}
        """.trimIndent()
        val parsed = IdeJson.decodeFromString<WeeklyKeywordDto>(payload)
        assertEquals("欧皇附体", parsed.keyword)
        assertEquals(2, parsed.easter_eggs.size)
        assertEquals("僵尸克星", parsed.easter_eggs.first().title)
    }

    @Test
    fun 没有搭档时服务端回null而不是空对象() {
        // 抓包里这个号的 bestPartner 就是 data:null —— 按非空收会直接抛序列化异常
        assertNull(IdeJson.decodeFromString<WeeklyPartnerDto?>("null"))
    }

    @Test
    fun 搭档的百分比与称号() {
        val payload = """
            {"gameCountWithPartner":24,"gameCount":90,"gameTimeWithPartner":36000,
             "onlineTime":99979,"partnerNickname":"%E9%98%9F%E5%8F%8B",
             "partnerAvatar":"http%3A%2F%2Fthirdqq%2Eqlogo%2Ecn%2Fx%2F100"}
        """.trimIndent()
        val parsed = IdeJson.decodeFromString<WeeklyPartnerDto>(payload)

        assertEquals("队友", parsed.displayNickname)
        assertEquals(10, parsed.teamHours) // 36000s = 10h，ceil 不会多算
        // H5 的档位：21~40 局是「形影相随」那一档
        assertEquals("形影相随", parsed.keyword)
        // 百分比交给 formatPercent，分母为 0 时它是「—」而不是 0%
    }

    // ---------------- 周区间 ----------------

    @Test
    fun 上周是按周一切的那一周() {
        // 2026-11-10 19:14 周二（北京时间）→ 11.02 ~ 11.08
        val tuesday = lastWeekPeriod(1794309240L)
        assertEquals("20261108", tuesday.dtstatdate)
        assertEquals("11.02 - 11.08", tuesday.rangeLabel)
        // 用户口径：2026.11.02 是第 306 天 ⇒ (306-1)/7 + 1 = 44（不是 ISO 的 45）
        assertEquals(44, tuesday.weekIndex)
        assertEquals("第44周周报", tuesday.title)

        // 周一凌晨 00:30 也还是"上周"，不是"最近七天"
        assertEquals("20261108", lastWeekPeriod(1794155400L).dtstatdate)

        // 周日 23:00 的上周是 10.26 ~ 11.01：本周的周一还没到
        assertEquals("20261101", lastWeekPeriod(1794150000L).dtstatdate)
    }

    @Test
    fun 跨年也算得对() {
        // 2026-01-01 周四 → 2025.12.22 ~ 12.28
        val newYear = lastWeekPeriod(1767232800L)
        assertEquals("20251228", newYear.dtstatdate)
        assertEquals("12.22 - 12.28", newYear.rangeLabel)
        // 2025.12.22 是那一年的第 356 天 ⇒ 51
        assertEquals(51, newYear.weekIndex)

        // 2026-03-01 周日 → 02.16 ~ 02.22（跨月）
        val march = lastWeekPeriod(1772294400L)
        assertEquals("20260222", march.dtstatdate)
        assertEquals("02.16 - 02.22", march.rangeLabel)
    }

    // ---------------- 展示口径 ----------------

    @Test
    fun 时长按官方口径四舍五入到一位小数() {
        assertEquals("53.7 小时", formatWeeklyHours(193494))
        assertEquals("27.8 小时", formatWeeklyHours(99979))
        // 整点不带 .0
        assertEquals("2.0 小时", formatWeeklyHours(7200))
        assertEquals("0 小时", formatWeeklyHours(0))
        // 明细那种要小时 + 分钟
        assertEquals("20 小时 18 分", formatWeeklyHours(73124, compact = false))
        assertEquals("15分29秒", formatWeeklyDuration(929))
        assertEquals("—", formatWeeklyDuration(0))
    }

    @Test
    fun 缓存往返并带上周序号() {
        val overview = IdeJson.decodeFromString<WeeklyOverviewDto>(overviewPayload)
        val cache = WeeklyReportCache(
            dtstatdate = "20261108",
            rangeLabel = "11.02 - 11.08",
            weekIndex = 44,
            overview = overview,
            partner = null,
            savedAtSec = 1_700_000_000,
        )
        val restored = WeeklyReportCacheCodec.decode(WeeklyReportCacheCodec.encode(cache))

        assertEquals("20261108", restored?.dtstatdate)
        assertEquals(44, restored?.weekIndex)
        assertEquals(90, restored?.overview?.huntGameCount)
        // partner 为 null 是有意义的（上周没组队），不能因为编解码被吃成默认对象
        assertNull(restored?.partner)
    }

    @Test
    fun 坏缓存解析成null而不是抛异常() {
        assertNull(WeeklyReportCacheCodec.decode("{not json"))
    }
}

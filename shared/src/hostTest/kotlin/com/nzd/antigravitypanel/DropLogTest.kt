package com.nzd.antigravitypanel

import com.nzd.antigravitypanel.data.remote.IdeJson
import com.nzd.antigravitypanel.data.remote.dto.GoldenDropDto
import com.nzd.antigravitypanel.data.remote.dto.GoldenItemsDto
import com.nzd.antigravitypanel.data.repo.DropLogCache
import com.nzd.antigravitypanel.data.repo.DropLogCacheCodec
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * 金品掉落记录（`season.report.goldenItems`）。
 *
 * 夹具是 2026-11-09 抓包里 `jData.data.data` 的原样片段 —— 这个接口和
 * `center.user.map.drop` 长得像但字段完全不同，靠编的 JSON 测不出问题。
 */
class DropLogTest {

    /** 抓包原文（两条，字段未做任何加工）。 */
    private val payload = """
        {"total":2,"list":[
          {"iGoodsID":20113000037,"itemName":"血怨","quality":4,
           "iconURL":"https://nzm.playerhub.qq.com/playerhub/60106/mapitem/20113000037.PNG",
           "dropTime":"2026-11-07 17:12:29","dropTimestamp":1794042749,
           "iDungeonID":2004085,"dungeonName":"精绝古城","mapID":17,
           "subModeType":"折磨I","isFirstDrop":false},
          {"iGoodsID":20113000044,"itemName":"蛇神之矛","quality":4,
           "iconURL":"https://nzm.playerhub.qq.com/playerhub/60106/mapitem/20113000044.PNG",
           "dropTime":"2026-11-06 21:59:09","dropTimestamp":1793973549,
           "iDungeonID":2004075,"dungeonName":"昆仑神宫","mapID":16,
           "subModeType":"折磨I","isFirstDrop":true}
        ]}
    """.trimIndent()

    @Test
    fun 抓包原文能解析出掉落记录() {
        val parsed = IdeJson.decodeFromString<GoldenItemsDto>(payload)
        assertEquals(2, parsed.total)
        assertEquals(2, parsed.list.size)

        val first = parsed.list.first()
        assertEquals("血怨", first.itemName)
        assertEquals(4, first.quality)
        assertEquals("精绝古城", first.dungeonName)
        assertEquals("折磨I", first.subModeType)
        // 两个时间字段都要在：dropTime 直接展示，dropTimestamp 用来排序
        assertEquals("2026-11-07 17:12:29", first.dropTime)
        assertEquals(1794042749L, first.dropTimestamp)
        assertEquals(true, parsed.list[1].isFirstDrop)
    }

    @Test
    fun 地图难度拼成一行且缺哪段就不留分隔符() {
        val both = GoldenDropDto(dungeonName = "精绝古城", subModeType = "折磨I")
        assertEquals("精绝古城 · 折磨I", both.stageLabel)
        assertEquals("精绝古城", GoldenDropDto(dungeonName = "精绝古城").stageLabel)
        assertEquals("折磨I", GoldenDropDto(subModeType = "折磨I").stageLabel)
        assertEquals("", GoldenDropDto().stageLabel)
    }

    @Test
    fun 缓存往返不丢() {
        val decoded = IdeJson.decodeFromString<GoldenItemsDto>(payload)
        val raw = DropLogCacheCodec.encode(
            DropLogCache(items = decoded.list, total = decoded.total, savedAtSec = 1_700_000_000),
        )
        val restored = DropLogCacheCodec.decode(raw)
        assertEquals(decoded.list, restored?.items)
        assertEquals(2, restored?.total)
        // 缓存里必须带着图标地址和地图难度：少了它们二级页只剩名字
        assertEquals("https://nzm.playerhub.qq.com/playerhub/60106/mapitem/20113000037.PNG", restored?.items?.first()?.iconURL)
        assertEquals("折磨I", restored?.items?.first()?.subModeType)
    }

    @Test
    fun 坏掉的缓存返回null而不是抛异常() {
        assertNull(DropLogCacheCodec.decode(""))
        assertNull(DropLogCacheCodec.decode("{ 这不是 json"))
        assertNull(DropLogCacheCodec.decode("""{"items":[{"itemName":"血"""))
    }

    @Test
    fun 空缓存是空表而不是null() {
        // 没缓存时要能走到"正在拉取"，不能因为解码出 null 就在页面里崩掉
        val restored = DropLogCacheCodec.decode(DropLogCacheCodec.encode(DropLogCache()))
        assertEquals(emptyList<GoldenDropDto>(), restored?.items)
        assertEquals(0, restored?.total)
    }
}

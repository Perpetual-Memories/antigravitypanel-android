package com.nzd.antigravitypanel.data.remote.dto

import com.nzd.antigravitypanel.data.remote.LenientInt
import com.nzd.antigravitypanel.data.remote.LenientLong
import kotlinx.serialization.Serializable

/**
 * `season.report.goldenItems`：金品掉落记录。
 *
 * 字段名**原样照服务端**（`iGoodsID` / `iconURL` / `subModeType` 这种大小写混排
 * 不是笔误）—— 换一套自己的命名，下次抓包核对就得在两边来回翻译。
 *
 * @param total 服务端记录的**总条数**。抓包里它和 `list.size` 相等，但保留这个字段：
 *   以后服务端要是改成截断下发，UI 就能据此说明"只显示了最近 N 条"。
 */
@Serializable
data class GoldenItemsDto(
    @Serializable(with = LenientInt::class)
    val total: Int = 0,
    val list: List<GoldenDropDto> = emptyList(),
)

/**
 * 一件金品掉落。
 *
 * @param quality 品质。实测这批记录全是 4（传说），仍按数值收 —— 以后下发史诗时不至于读崩。
 * @param iconURL 官方 CDN 上的图标地址，可直接给 Coil 加载。
 * @param dropTime 服务端格式化好的 `yyyy-MM-dd HH:mm:ss`（东八区），直接展示即可。
 * @param dungeonName 产出地图名，例如「精绝古城」。
 * @param subModeType 难度名，例如「折磨I」。它和 [dungeonName] 拼起来才是完整的
 *   「哪张图的哪个难度」—— 只有地图名的话，同一张图的八个难度会看起来一模一样。
 */
@Serializable
data class GoldenDropDto(
    @Serializable(with = LenientLong::class)
    val iGoodsID: Long = 0,
    val itemName: String = "",
    @Serializable(with = LenientInt::class)
    val quality: Int = 0,
    val iconURL: String = "",
    val dropTime: String = "",
    @Serializable(with = LenientLong::class)
    val dropTimestamp: Long = 0,
    @Serializable(with = LenientInt::class)
    val iDungeonID: Int = 0,
    val dungeonName: String = "",
    @Serializable(with = LenientInt::class)
    val mapID: Int = 0,
    val subModeType: String = "",
    val isFirstDrop: Boolean = false,
) {
    /**
     * 「地图 · 难度」那一行。
     *
     * 两段都可能缺：老记录没有 `subModeType`（服务端后来才加），
     * 新地图没进配置时 `dungeonName` 也会是空串。缺一段就只画另一段，
     * 不要留下「· 折磨I」这种前面挂着一个点的残句。
     */
    val stageLabel: String
        get() = when {
            dungeonName.isBlank() -> subModeType
            subModeType.isBlank() -> dungeonName
            else -> "$dungeonName · $subModeType"
        }
}

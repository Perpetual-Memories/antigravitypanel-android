package com.nzd.antigravitypanel.data.settings

/**
 * 概览页「在线时长」那张卡当前展示哪一种内容。
 *
 * 两张是**可替换**的：在线时长是默认，切成小目标后卡片改成显示某张猎场图的累计进度。
 * 切换是纯展示偏好，不影响任何统计口径。
 */
enum class OnlineCardContent(val label: String) {
    PLAYTIME("在线时长"),
    SMALL_GOAL("小目标"),
}

/** 「小目标」统计哪种口径。 */
enum class SmallGoalType(val label: String, val unit: String) {
    /** 总通关局数（官方 `map.stats` 的 total 就是各难度通关数之和）。 */
    CLEARS("总通关局数", "局"),

    /** 僵尸猎场积分（各难度通关数 × 权重）。 */
    SCORE("总积分", "分"),
}

/**
 * 概览页在线时长卡切成「小目标」后的目标配置。
 *
 * 落盘成一行 `mapId|typeName|target`，不带 JSON —— 字段少，手改也看得懂。
 * `target` 必须 > 0，否则解码成 null（等于没设置，卡片退回在线时长）。
 */
data class SmallGoal(
    val mapId: Int,
    val type: SmallGoalType,
    val target: Int,
) {
    fun encode(): String = "$mapId|${type.name}|$target"

    companion object {
        /** 新建小目标时预选的地图：丛林魅影（和示例一致，也是猎场常驻图）。 */
        const val DEFAULT_MAP_ID = 15

        fun decode(raw: String?): SmallGoal? {
            if (raw.isNullOrBlank()) return null
            val parts = raw.split('|')
            if (parts.size != 3) return null
            val mapId = parts[0].toIntOrNull()?.takeIf { it > 0 } ?: return null
            val type = SmallGoalType.entries.firstOrNull { it.name == parts[1] } ?: return null
            val target = parts[2].toIntOrNull()?.takeIf { it > 0 } ?: return null
            return SmallGoal(mapId, type, target)
        }
    }
}

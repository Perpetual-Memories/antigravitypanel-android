package com.nzd.antigravitypanel.data.settings

/**
 * 概览页「每日签到」卡片里可分别勾选显示的四块签到。
 *
 * 纯展示设置：未勾选的项目照旧请求、照旧自动领取，只是不在概览卡片里占一行；
 * 每日签到二级页不接这个设置，照旧全部显示。
 */
enum class OverviewSignInItem(val label: String) {
    /** 活动中心每日签到。 */
    MINI_PROGRAM("小程序活动中心签到"),

    /** 游戏中心周签到礼包（QQ 凭证）。 */
    QQ_GIFT("QQ游戏中心周签到礼包"),

    /** 心悦悦享卡每日礼包。 */
    XINYUE("悦享卡每日礼包"),

    /** 超核组队活动。 */
    SUPERCORE("超核活动（含组队）"),
    ;

    companion object {
        /** 默认四块全显示。 */
        val DEFAULT: Set<OverviewSignInItem> = entries.toSet()

        /** 存盘形式：`MINI_PROGRAM,QQ_GIFT,…`。空集合存成空串（= 全部不显示，不能当成默认值）。 */
        fun encode(items: Set<OverviewSignInItem>): String =
            entries.filter { it in items }.joinToString(",") { it.name }

        /** 读盘：`null` = 从没设置过 → 默认全显示；`""` = 用户全部取消 → 空集合。 */
        fun decode(stored: String?): Set<OverviewSignInItem> {
            if (stored == null) return DEFAULT
            return stored.split(',')
                .mapNotNull { name -> entries.firstOrNull { it.name == name } }
                .toSet()
        }
    }
}

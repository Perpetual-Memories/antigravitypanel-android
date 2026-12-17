package com.nzd.antigravitypanel.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import top.yukonga.miuix.kmp.basic.TabRow
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow

/**
 * 3 项左右的分段标签条：有页面 backdrop 时走 0.9.5 的 [GlassSegmentedTabRow]（玻璃轨道 +
 * 滑动指示器），没有 backdrop（关掉玻璃 / 不支持 RuntimeShader）时退回普通 [TabRow]。
 *
 * 多到 6–7 项的日期条（每日简报）**不要**用它：GlassSegmentedTabRow 每格平分轨道宽度，
 * 七格挤在屏宽里文字会被压碎；那种场景继续用可横向滚动的 TabRow。
 */
@Composable
fun AppSegmentedTabRow(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val backdrop = LocalPageBackdrop.current
    val index = selectedIndex.coerceIn(0, (tabs.size - 1).coerceAtLeast(0))
    if (backdrop != null) {
        GlassSegmentedTabRow(
            tabs = tabs,
            selectedIndex = index,
            onSelect = onSelect,
            backdrop = backdrop,
            modifier = modifier,
        )
    } else {
        TabRow(
            tabs = tabs,
            selectedTabIndex = index,
            onTabSelected = onSelect,
            modifier = modifier,
        )
    }
}

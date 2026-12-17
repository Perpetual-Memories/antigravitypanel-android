package com.nzd.antigravitypanel.ui.mapdist

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import com.nzd.antigravitypanel.domain.MapSeason
import com.nzd.antigravitypanel.ui.component.GlassMenuLayer
import com.nzd.antigravitypanel.ui.component.LocalPageBackdrop
import com.nzd.antigravitypanel.ui.component.imageVector
import com.nzd.antigravitypanel.ui.component.rememberGlassMenuState
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 地图分布的筛选菜单：顶栏右上角图标 + 下拉。
 *
 * 两组，中间由组件自己插一条分割线（`GlassIconDropdownMenu` 的 `entries`
 * 重载会在组与组之间画 `HorizontalDivider`，不用自己塞一条假 item ——
 * 假 item 既会被当成可点的行，也会被 `DropdownItem` 的选中态逻辑带上勾）：
 *
 * 1. **赛季**（猎场 / 塔防各一份，新赛季在前），可多选。
 * 2. **仅显示未毕业的地图**（掉落物没全部解锁的才摆出来），单选式开关。
 *
 * 为什么赛季不跟这个开关并成一列：一个是"看哪几季"，一个是"看哪些还没齐"，
 * 混在一起会让"全勾"和"这个开关开着"看起来是同一种状态。
 *
 * @param seasons 当前模式的赛季
 * @param selected 勾了哪些 key。**null = 全选**（一次都没设过），
 *   进来第一次打开时五个都必须显示成勾着
 * @param onToggle 点一项就切该项的勾选
 * @param hideCompleted 「仅显示未毕业的地图」当前是否开着
 * @param onToggleHideCompleted 点那一项时切开关
 */
@Composable
fun MapSeasonFilterMenu(
    seasons: List<MapSeason>,
    selected: Set<String>?,
    onToggle: (String) -> Unit,
    hideCompleted: Boolean,
    onToggleHideCompleted: () -> Unit,
    enabled: Boolean = true,
) {
    val selectedKeys = selected ?: seasons.mapTo(mutableSetOf()) { it.key }

    val entries = listOf(
        DropdownEntry(
            items = seasons.map { season ->
                DropdownItem(
                    text = season.title,
                    selected = season.key in selectedKeys,
                    onClick = { onToggle(season.key) },
                )
            },
        ),
        DropdownEntry(
            items = listOf(
                DropdownItem(
                    text = "仅显示未毕业的地图",
                    selected = hideCompleted,
                    onClick = onToggleHideCompleted,
                ),
            ),
        ),
    )

    val anchor = rememberGlassPopupAnchor()
    val menu = rememberGlassMenuState()
    val dismiss = remember(menu) { menu::dismiss }
    val backdrop = LocalPageBackdrop.current
    val tint = MiuixTheme.colorScheme.onSurface

    GlassMenuLayer(menu) {
        GlassIconDropdownMenu(
            show = menu.isOpen,
            onDismissRequest = dismiss,
            anchor = anchor,
            anchorContent = { Icon(MiuixIcons.Symbol.Tune.imageVector, null, tint = tint) },
            entries = entries,
            backdrop = backdrop,
            // 五个赛季常常要连着调整，选一个就收起的话得反复点开。
            // 关掉靠点周围空白。
            collapseOnSelection = false,
        )
    }
    GlassIconButton(
        onClick = { if (menu.isOpen) menu.dismiss() else menu.open() },
        modifier = Modifier
            .alpha(if (enabled) 1f else 0.38f)
            .glassPopupAnchor(
                anchor = anchor,
                cornerRadius = GlassTopAppBarDefaults.ButtonSize / 2,
                floating = true,
            ),
    ) {
        Icon(
            imageVector = MiuixIcons.Symbol.Tune.imageVector,
            contentDescription = "筛选地图",
            modifier = Modifier.glassPopupAnchorContent(anchor),
            tint = tint,
        )
    }
}

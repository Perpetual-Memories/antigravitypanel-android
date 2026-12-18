package com.nzd.antigravitypanel.ui.component

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.zIndex
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassPopupDefaults
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.GlassTransformPopup
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * Glass 弹层的宿主机（照 KernelSU `component/miuix/GlassListMenu.kt` 的
 * `GlassMenuHost` / `GlassMenuLayer`）。
 *
 * 0.9.5 的 `GlassTransformPopup` / `GlassPopup` / `GlassIconDropdownMenu` 都是
 * `BoxScope` 上的整屏弹层：必须摆在一个**铺满整屏**的 `Box` 里，并且常常要离开
 * 触发控件所在的顶栏／卡片（那些容器会裁切、或者尺寸只有一行高）。所以这里在
 * 应用根部放一个宿主 `GlassMenuHost`，触发点只用 `GlassMenuLayer(menu) { ... }`
 * 把弹层登记进来 —— 弹层在宿主那层组合，天然盖在所有页面与弹窗之上。
 */
private val LocalGlassMenus = staticCompositionLocalOf<GlassMenuHostState?> { null }

private class GlassMenuEntry(
    val menu: GlassMenuState,
    val content: @Composable BoxScope.() -> Unit,
)

private class GlassMenuHostState {
    val entries = mutableStateListOf<GlassMenuEntry>()
    var latest by mutableStateOf<GlassMenuState?>(null)
        private set

    fun open(menu: GlassMenuState) {
        if (latest === menu) return
        latest?.dismiss()
        latest = menu
    }

    fun remove(entry: GlassMenuEntry) {
        entries.remove(entry)
        if (latest === entry.menu) latest = null
    }
}

/** 一个 Glass 弹层的开关状态；由 [rememberGlassMenuState] 创建、挂在最上层宿主里。 */
class GlassMenuState internal constructor(private val onOpen: (GlassMenuState) -> Unit) {
    var isOpen by mutableStateOf(false)
        private set

    fun open() {
        onOpen(this)
        isOpen = true
    }

    fun dismiss() {
        isOpen = false
    }
}

@Composable
fun rememberGlassMenuState(): GlassMenuState {
    val host = LocalGlassMenus.current
    return remember(host) { GlassMenuState { host?.open(it) } }
}

/** 根级弹层宿主：包住全部 UI，登记的 Glass 弹层画在最后（最上层）。 */
@Composable
fun GlassMenuHost(content: @Composable () -> Unit) {
    val host = remember { GlassMenuHostState() }
    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalGlassMenus provides host, content = content)
        host.entries.forEach { entry ->
            key(entry) {
                Box(
                    // ⚠️ 必须 fillMaxSize：GlassIconDropdownMenu 最外层是
                    // `Box(Modifier.matchParentSize())`，宿主给的 Box 要是没尺寸
                    // （只有 matchParentSize 子节点），它会被量成 0 —— 表现就是
                    // 点按后按钮隐掉、菜单却不出来。
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(if (host.latest === entry.menu) 1f else 0f)
                        .focusProperties { if (!entry.menu.isOpen) canFocus = false },
                    content = entry.content,
                )
            }
        }
    }
}

/** 把 [content] 这个 Glass 弹层登记到宿主里；生命周期跟着调用点走。 */
@Composable
fun GlassMenuLayer(menu: GlassMenuState, content: @Composable BoxScope.() -> Unit) {
    val host = LocalGlassMenus.current
    if (host == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .focusProperties { if (!menu.isOpen) canFocus = false },
            content = content,
        )
        return
    }
    val currentContent by rememberUpdatedState(content)
    val entry = remember(menu) { GlassMenuEntry(menu) { currentContent() } }
    DisposableEffect(host, entry) {
        host.entries.add(entry)
        onDispose { host.remove(entry) }
    }
}

/**
 * 顶栏／头部的玻璃图标菜单按钮：`GlassIconButton` + `GlassTransformPopup`。
 * 点按展开、再点收起；弹层锚在这颗按钮上（收起动画会缩回按钮位置）。
 */
@Composable
fun GlassMenuButton(
    icon: ImageVector,
    contentDescription: String,
    modifier: Modifier = Modifier,
    tint: Color = MiuixTheme.colorScheme.onSurface,
    /**
     * false = 只画图标本身、不铺玻璃圆底。
     * 用在弹层标题栏这种没有可下滑页面当 backdrop 的地方（QQ 周签到弹层的「更多」）。
     */
    showBackground: Boolean = true,
    content: @Composable ColumnScope.(dismiss: () -> Unit) -> Unit,
) {
    val anchor = rememberGlassPopupAnchor()
    val menu = rememberGlassMenuState()
    val dismiss = remember(menu) { menu::dismiss }
    val backdrop = LocalPageBackdrop.current
    GlassMenuLayer(menu) {
        GlassTransformPopup(
            show = menu.isOpen,
            onDismissRequest = dismiss,
            anchor = anchor,
            backdrop = backdrop,
            anchorContent = { Icon(icon, null, tint = tint) },
        ) { content(dismiss) }
    }
    if (showBackground) {
        GlassIconButton(
            onClick = { if (menu.isOpen) menu.dismiss() else menu.open() },
            modifier = modifier.glassPopupAnchor(
                anchor = anchor,
                cornerRadius = GlassTopAppBarDefaults.ButtonSize / 2,
                floating = true,
            ),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.glassPopupAnchorContent(anchor),
                tint = tint,
            )
        }
    } else {
        val interactionSource = remember { MutableInteractionSource() }
        Box(
            modifier = modifier
                .size(GlassTopAppBarDefaults.ButtonSize)
                .glassPopupAnchor(
                    anchor = anchor,
                    cornerRadius = GlassTopAppBarDefaults.ButtonSize / 2,
                    floating = true,
                )
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = { if (menu.isOpen) menu.dismiss() else menu.open() },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.glassPopupAnchorContent(anchor),
                tint = tint,
            )
        }
    }
}

/**
 * 把 0.9.5 basic 的 `DropdownEntry / DropdownItem` 列表渲染成 Glass 弹层条目。
 * `collapseOnSelection` = false 时点条目只回调、不自动收起（多选场景）。
 */
@Composable
fun GlassPopupMenuItems(
    entries: List<DropdownEntry>,
    dismiss: () -> Unit,
    collapseOnSelection: Boolean = true,
) {
    entries.forEachIndexed { groupIndex, entry ->
        entry.items.forEach { item ->
            GlassPopupItem(
                text = item.text,
                summary = item.summary,
                enabled = entry.enabled && item.enabled,
                selected = item.selected,
                onClick = {
                    item.onClick?.invoke()
                    if (collapseOnSelection) dismiss()
                },
            )
        }
        if (groupIndex < entries.lastIndex) {
            HorizontalDivider(
                modifier = Modifier.padding(
                    horizontal = GlassPopupDefaults.DividerPaddingHorizontal,
                    vertical = GlassPopupDefaults.DividerPaddingVertical,
                ),
                thickness = GlassPopupDefaults.DividerThickness,
            )
        }
    }
}

package com.nzd.antigravitypanel.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.LocalOverScrollState
import top.yukonga.miuix.kmp.utils.OverScrollState

/**
 * 页面级 backdrop 宿主（自 HyperIsland `BlurBars.kt` 搬来，0.9.5 起只保留两块）：
 * `BarBlurHost` 开离屏 layer 并把 backdrop 通过 Local 提供下去，
 * `BarBackdropContent` 把页面内容画进这块 layer；顶栏 / 底栏 / 弹层用 0.9.5 的
 * `GlassTopAppBar` / `GlassNavigationBar` / `GlassDialog` 等从 `LocalPageBackdrop`
 * 取它做采样。少了 `BarBackdropContent` 那一环，Glass 组件糊的就是一层纯色。
 */
internal val LocalBarBlurEnabled = staticCompositionLocalOf { false }

internal val LocalBarBlurBackdrop = staticCompositionLocalOf<LayerBackdrop?> { null }

/**
 * 0.9.5 Glass 组件族的 backdrop 来源（KernelSU 同款）。
 *
 * [BarBlurHost] 会把它和 [LocalBarBlurBackdrop] 一起提供；`GlassTopAppBar` /
 * `GlassDialog` / `GlassBottomSheet` / `GlassSegmentedTabRow` 都从这里取采样源。
 * 根级（AppContent）另有一份覆盖整页的 backdrop，给挂在页面之外的弹层用。
 */
val LocalPageBackdrop = compositionLocalOf<LayerBackdrop?> { null }

/**
 * 悬浮底栏占掉的高度（含它自己的下边距）。
 *
 * 一级页必须自己在 `contentPadding` 上补这一段：底栏是浮在内容之上的，
 * 宿主 Scaffold 给一级页的 padding 里没有它（一级页自己带顶栏，一看就明白的那套
 * 「Scaffold 替你把上下都算好」在这里不成立）。
 */
internal val LocalRootBottomBarPadding = staticCompositionLocalOf { 0.dp }

/**
 * 磨砂的宿主：开离屏 layer 并把 [content] 整个包进 [Box]。
 *
 * 只有 RuntimeShader 可用时才建 backdrop，否则后面一律退化成不透明表面色——
 * 不这么做的话，低端机上 `progressiveTextureBlur` 拿不到采样结果，
 * 顶栏会变成一块实色，比直接退化还难看。
 *
 * @param captureForEffects 关掉磨砂但仍然要 backdrop 的场景（比如返回手势的虚化层）。
 */
@Composable
fun BarBlurHost(
    enabled: Boolean,
    captureForEffects: Boolean = false,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val surfaceColor = MiuixTheme.colorScheme.surface
    val backdrop = if ((enabled || captureForEffects) && isRuntimeShaderSupported()) {
        rememberLayerBackdrop(backgroundColor = surfaceColor)
    } else {
        null
    }
    // ⚠️ 每页一个 OverScrollState，并在这里 Provide 下去：
    // 顶栏（玻璃读它）和页面内容里的 `.overScrollVertical()`（写它）必须拿到**同一个实例**，
    // 「顶部下拉回弹也让玻璃显形」那条判据才成立。
    // 不显式 Provide 的话两边都会落到 `compositionLocalOf` 那个**全局共享的默认实例**上，
    // 二级页盖在一级页上时，下面那页的 overscroll 会把上面那页的玻璃也点亮。
    // 做法照 NexioSchedule `DocumentPageScaffold` 的 `pageOverScrollState`。
    val pageOverScrollState = remember { OverScrollState() }
    CompositionLocalProvider(
        LocalBarBlurEnabled provides enabled,
        LocalBarBlurBackdrop provides backdrop,
        LocalPageBackdrop provides backdrop,
        LocalOverScrollState provides pageOverScrollState,
    ) {
        Box(modifier = modifier.fillMaxSize()) {
            content()
        }
    }
}

/**
 * 把页面内容接进 backdrop。
 *
 * 必须包在 **铺满整屏** 的那一层上，而且它里面不能再拿顶栏高度去 padding——
 * 内容要一直画到屏幕顶边，滚动时从顶栏底下穿过去，顶栏才有东西可糊。
 * 页面的"躲开顶栏"靠列表自己的 `contentPadding` 实现，不是靠裁掉这块区域。
 */
@Composable
fun BarBackdropContent(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val backdrop = LocalBarBlurBackdrop.current
    Box(
        modifier = modifier.then(
            if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier,
        ),
    ) {
        content()
    }
}

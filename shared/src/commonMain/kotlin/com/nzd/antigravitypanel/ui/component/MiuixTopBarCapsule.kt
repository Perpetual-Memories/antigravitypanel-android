package com.nzd.antigravitypanel.ui.component

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.flow.distinctUntilChanged
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.glass.GlassMotion
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.glass.glassShadow
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.GlassShadows

/**
 * 顶栏按钮玻璃的显隐进度，完全对齐 Miuix 0.9.5 `GlassTopAppBar` 内部那份：
 * - 判据：`contentOffset < -1f || overscrollOffset < -1f`；
 * - 过渡：`GlassMotion.topBarButtonFloat()`（350ms LinearEasing）。
 *
 * 账号胶囊和顶栏右侧的 `GlassIconButton` 用同一套状态，才会同时出现、同时消失。
 * 旧版 `rememberTopBarGlassProgress` 是 NexioSchedule 的弹簧 / 10dp 阈值，
 * 和 0.9.5 的新按钮对不上，现在只留给 Wiki 的 Luna 胶囊（显式传入固定进度）。
 */
@Composable
internal fun rememberMiuixTopBarButtonProgress(scrollBehavior: ScrollBehavior): State<Float> {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(scrollBehavior) {
        snapshotFlow {
            val state = scrollBehavior.state
            state.contentOffset < -1f || state.overscrollOffset < -1f
        }
            .distinctUntilChanged()
            .collect { visible ->
                progress.animateTo(
                    targetValue = if (visible) 1f else 0f,
                    animationSpec = GlassMotion.topBarButtonFloat(),
                )
            }
    }
    return progress.asState()
}

/**
 * 顶栏里的**宽胶囊**（概览页账号信息）玻璃底，材质对齐 Miuix 0.9.5 `GlassIconButton`：
 * `GlassTopAppBarDefaults.buttonMaterial()/buttonStroke()/buttonFill()` +
 * `Modifier.glassPanel(shading = false)` + `GlassShadows.Regular`，高 44dp 的胶囊形状。
 *
 * 显隐：外层 `glassShadow` 的 alpha 和材质层的 `graphicsLayer.alpha` 都取 [progress]；
 * 进度为 0 时不创建玻璃节点（等价 `GlassIconButton` 里的 `enabled = keepMaterial`），
 * 静置/停在顶部时只画图标和文字，不采样背景。
 */
@Composable
internal fun MiuixTopBarCapsuleSurface(
    modifier: Modifier = Modifier,
    progress: State<Float> = LocalTopBarGlassProgress.current,
    content: @Composable BoxScope.() -> Unit,
) {
    val alpha = progress.value.coerceIn(0f, 1f)
    val visible = alpha > 0f
    val backdrop = LocalPageBackdrop.current
    val capsuleShape = remember { GlassShape(GlassTopAppBarDefaults.ButtonSize / 2) }
    val material = GlassTopAppBarDefaults.buttonMaterial()
    val stroke = GlassTopAppBarDefaults.buttonStroke()
    val fill = GlassTopAppBarDefaults.buttonFill()

    Box(
        modifier = modifier.glassShadow(
            shape = capsuleShape,
            shadow = GlassShadows.Regular,
            alpha = alpha,
        ),
    ) {
        if (visible) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer { this.alpha = alpha }
                    .glassPanel(
                        backdrop = backdrop,
                        shape = capsuleShape,
                        style = GlassDefaults.Style,
                        alpha = 1f,
                        material = material,
                        stroke = stroke,
                        shadow = null,
                        shading = false,
                        fallback = Modifier.clip(capsuleShape).background(fill),
                    ),
            )
        }
        content()
    }
}

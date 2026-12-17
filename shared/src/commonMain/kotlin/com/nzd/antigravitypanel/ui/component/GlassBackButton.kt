package com.nzd.antigravitypanel.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 二级页顶栏左侧的标准玻璃返回键：放进 [top.yukonga.miuix.kmp.glass.GlassTopAppBar]
 * 的 `navigationIcon` 槽位。玻璃底随页面滚动淡入，图标始终可见 —— 老版
 * `TopBarGlassBackButton` 的职责由 0.9.5 的 GlassTopAppBar + GlassIconButton 接管。
 */
@Composable
fun GlassBackButton(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    GlassIconButton(onClick = onBack, modifier = modifier) {
        Icon(
            imageVector = MiuixIcons.Symbol.Back.imageVector,
            contentDescription = "返回",
            tint = MiuixTheme.colorScheme.onSurface,
        )
    }
}

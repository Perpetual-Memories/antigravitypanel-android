package com.nzd.antigravitypanel.ui.component

import androidx.compose.runtime.Composable
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * KernelSU 同款的页面级 backdrop 工厂。
 *
 * 只有开了模糊且设备支持 RuntimeShader 时才建离屏层；否则返回 null，
 * 所有 Glass 组件在 `backdrop == null` 时自动退化成纯色表面。
 */
@Composable
fun rememberBlurBackdrop(enableBlur: Boolean): LayerBackdrop? {
    if (!enableBlur || !isRuntimeShaderSupported()) return null
    return rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.surface)
}

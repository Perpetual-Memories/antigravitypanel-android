package com.nzd.antigravitypanel.ui.onboarding

import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.text.TextStyle
import com.haooz.nexioui.theme.NexioLightColorScheme
import com.haooz.nexioui.theme.NexioTheme
import com.haooz.softglass.GlassMaterialLevel
import com.haooz.softglass.SoftGlassTheme

/**
 * 引导作用域主题：固定浅色 + 柔光玻璃档。
 *
 * 等价于 NexioSchedule 的 `AppNexioTheme(rememberAppThemeColors(isDark = false, monetEnabled = false))`：
 * 非动态取色时直接取 `NexioLightColorScheme`，所以玻璃按钮、开关、卡片、文字都是 Nexio 浅色那套配色。
 */
@Composable
internal fun OnboardingNexioTheme(content: @Composable () -> Unit) {
    SoftGlassTheme(level = GlassMaterialLevel.SOFT, isDark = false) {
        NexioTheme(isDark = false, colorScheme = NexioLightColorScheme) {
            CompositionLocalProvider(
                LocalContentColor provides NexioLightColorScheme.onBackground,
                LocalTextStyle provides TextStyle.Default,
                content = content,
            )
        }
    }
}

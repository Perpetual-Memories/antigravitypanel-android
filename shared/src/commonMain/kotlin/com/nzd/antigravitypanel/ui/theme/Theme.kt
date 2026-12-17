package com.nzd.antigravitypanel.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.Colors
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle

/**
 * 主题模式。数值与持久化取值绑定，勿随意调整。
 *
 * 0 跟随系统 / 1 浅色 / 2 深色 / 3 Monet 跟随系统 / 4 Monet 浅色 / 5 Monet 深色
 */
object ColorMode {
    const val SYSTEM = 0
    const val LIGHT = 1
    const val DARK = 2
    const val MONET_SYSTEM = 3
    const val MONET_LIGHT = 4
    const val MONET_DARK = 5

    /** 顺序即旧版设置页下拉顺序，下标必须与上面的常量值对上。 */
    val LABELS = listOf(
        "跟随系统",
        "浅色",
        "深色",
        "Monet 跟随系统",
        "Monet 浅色",
        "Monet 深色",
    )
}

/** 界面缩放范围，照 KernelSU 的「界面缩放」滑杆（80%–110%）。 */
const val PAGE_SCALE_MIN = 0.8f
const val PAGE_SCALE_MAX = 1.1f
const val DEFAULT_PAGE_SCALE = 1f

val LocalColorMode = compositionLocalOf { ColorMode.SYSTEM }

/** 当前是不是 Monet 系模式（3..5）。 */
fun isMonetColorMode(colorMode: Int): Boolean =
    colorMode == ColorMode.MONET_SYSTEM || colorMode == ColorMode.MONET_LIGHT || colorMode == ColorMode.MONET_DARK

/**
 * 打开 / 关闭 Monet 时保持当前的浅色·深色·跟随系统底色不变：
 * 0..2 与 3..5 一一对应（SYSTEM↔MONET_SYSTEM、LIGHT↔MONET_LIGHT、DARK↔MONET_DARK）。
 *
 * 引导的基础设置页和主题设置页的「启用 Monet 颜色」开关都按这一条映射。
 */
fun monetToggledColorMode(colorMode: Int, enabled: Boolean): Int {
    val current = colorMode.takeIf { it in ColorMode.SYSTEM..ColorMode.MONET_DARK } ?: ColorMode.SYSTEM
    val base = if (isMonetColorMode(current)) current - ColorMode.MONET_SYSTEM else current
    return if (enabled) base + ColorMode.MONET_SYSTEM else base
}

/** 由 [ColorMode] 推导当前是否深色，用于系统栏配色与液态玻璃高光。 */
fun resolveDarkTheme(colorMode: Int, systemDark: Boolean): Boolean = when (colorMode) {
    ColorMode.LIGHT, ColorMode.MONET_LIGHT -> false
    ColorMode.DARK, ColorMode.MONET_DARK -> true
    else -> systemDark
}

/**
 * 应用主题。
 *
 * 0.9.5 的 miuix `ThemeController` 支持 `keyColor` / `paletteStyle` / `colorSpec`
 * （materialkolor 的 DynamicScheme），照 KernelSU 的 `rememberMiuixThemeController`
 * 把「主题设置」页里的全套参数接进来：
 * - Monet 系模式下用 [keyColor] 当种子色（0 = 用系统动态色）；非 Monet 的 Light/Dark 直接取默认配色
 * - [paletteStyle] / [colorSpec] 用 miuix 枚举的序号（越界回退 TonalSpot / Spec2021）
 * - [pureBlackBackground]：Monet + 深色时把 background / surface 覆成纯黑（同 KernelSU）
 * - [pageScale]：用 `LocalDensity` 做全局显示缩放（同 KernelSU 的「界面缩放」）
 */
@Composable
fun AppTheme(
    colorMode: Int = ColorMode.SYSTEM,
    keyColor: Int = 0,
    paletteStyle: Int = 0,
    colorSpec: Int = 0,
    pureBlackBackground: Boolean = false,
    pageScale: Float = DEFAULT_PAGE_SCALE,
    content: @Composable () -> Unit,
) {
    val style = ThemePaletteStyle.entries.getOrNull(paletteStyle) ?: ThemePaletteStyle.TonalSpot
    val spec = ThemeColorSpec.entries.getOrNull(colorSpec) ?: ThemeColorSpec.Spec2021
    val dark = resolveDarkTheme(colorMode, isSystemInDarkTheme())
    val schemeMode = when (colorMode) {
        ColorMode.LIGHT -> ColorSchemeMode.Light
        ColorMode.DARK -> ColorSchemeMode.Dark
        ColorMode.MONET_SYSTEM -> ColorSchemeMode.MonetSystem
        ColorMode.MONET_LIGHT -> ColorSchemeMode.MonetLight
        ColorMode.MONET_DARK -> ColorSchemeMode.MonetDark
        else -> ColorSchemeMode.System
    }
    val controller = remember(colorMode, keyColor, spec, style, dark) {
        ThemeController(
            colorSchemeMode = schemeMode,
            keyColor = if (keyColor != 0) Color(keyColor) else null,
            colorSpec = spec,
            paletteStyle = style,
            isDark = dark,
        )
    }

    val baseDensity = LocalDensity.current
    val scale = pageScale.coerceIn(PAGE_SCALE_MIN, PAGE_SCALE_MAX)
    val scaledDensity = remember(baseDensity, scale) {
        Density(baseDensity.density * scale, baseDensity.fontScale)
    }

    CompositionLocalProvider(
        LocalColorMode provides colorMode,
        LocalDensity provides scaledDensity,
    ) {
        MiuixTheme(controller = controller) {
            val colors = MiuixTheme.colorScheme
            if (pureBlackBackground && isMonetColorMode(colorMode) && dark) {
                MiuixTheme(colors = colors.withPureBlackBackground(), content = content)
            } else {
                content()
            }
        }
    }
}

/** 当前是否处于深色主题。液态玻璃组件依赖它选择高光配色。 */
@Composable
fun isInDarkTheme(): Boolean = resolveDarkTheme(LocalColorMode.current, isSystemInDarkTheme())

/** 纯黑背景：与 KernelSU 的 `Colors.withPureBlackBackground()` 一致，只改 background / surface。 */
internal fun Colors.withPureBlackBackground(): Colors =
    copy(background = Color.Black, surface = Color.Black)

/**
 * 「主题设置」页两张模式预览卡的配色：Monet 模式下按当前参数现算一份预览配色，
 * 非 Monet 返回 null（卡片走默认渐变插画）。对应 KernelSU 的 `previewMonetColors`。
 */
@Composable
internal fun rememberPreviewColors(
    monetEnabled: Boolean,
    keyColor: Int,
    paletteStyle: Int,
    colorSpec: Int,
    dark: Boolean,
    pureBlackBackground: Boolean,
): Colors? {
    if (!monetEnabled) return null
    val style = ThemePaletteStyle.entries.getOrNull(paletteStyle) ?: ThemePaletteStyle.TonalSpot
    val spec = ThemeColorSpec.entries.getOrNull(colorSpec) ?: ThemeColorSpec.Spec2021
    val controller = remember(keyColor, spec, style, dark) {
        ThemeController(
            colorSchemeMode = if (dark) ColorSchemeMode.MonetDark else ColorSchemeMode.MonetLight,
            keyColor = if (keyColor != 0) Color(keyColor) else null,
            colorSpec = spec,
            paletteStyle = style,
            isDark = dark,
        )
    }
    val colors = controller.currentColors()
    return if (pureBlackBackground && dark) {
        remember(colors) { colors.withPureBlackBackground() }
    } else {
        colors
    }
}

package com.nzd.antigravitypanel.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nzd.antigravitypanel.ui.component.BarBackdropContent
import com.nzd.antigravitypanel.ui.component.BarBlurHost
import com.nzd.antigravitypanel.ui.component.GlassBackButton
import com.nzd.antigravitypanel.ui.component.LocalPageBackdrop
import com.nzd.antigravitypanel.ui.theme.ColorMode
import com.nzd.antigravitypanel.ui.theme.isMonetColorMode
import com.nzd.antigravitypanel.ui.theme.rememberPreviewColors
import com.nzd.antigravitypanel.ui.theme.resolveDarkTheme
import com.nzd.antigravitypanel.utils.shouldShowSplitPane
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.SliderDefaults
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.Colors
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.textStyles
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import androidx.compose.foundation.lazy.rememberLazyListState
import com.nzd.antigravitypanel.ui.component.rememberTopBarOverlap
import com.nzd.antigravitypanel.ui.component.overScrollTopAppBar

/** 强调色候选（与 KernelSU 同一组 15 色，外加 0 = 默认）。 */
private val KeyColorOptions: List<Int> = listOf(
    Color(0xFFF44336).toArgb(),
    Color(0xFFE91E63).toArgb(),
    Color(0xFF9C27B0).toArgb(),
    Color(0xFF673AB7).toArgb(),
    Color(0xFF3F51B5).toArgb(),
    Color(0xFF2196F3).toArgb(),
    Color(0xFF00BCD4).toArgb(),
    Color(0xFF009688).toArgb(),
    Color(0xFF4FAF50).toArgb(),
    Color(0xFFFFEB3B).toArgb(),
    Color(0xFFFFC107).toArgb(),
    Color(0xFFFF9800).toArgb(),
    Color(0xFF795548).toArgb(),
    Color(0xFF607D8F).toArgb(),
    Color(0xFFFF9CA8).toArgb(),
)

/** 强调色下拉的取值（0 = 默认，其后与 [KeyColorOptions] 一一对应）。 */
private val KeyColorValues: List<Int> = listOf(0) + KeyColorOptions

/** 强调色下拉的显示名，与 KernelSU 中文文案一致。 */
private val KeyColorLabels: List<String> = listOf(
    "默认",
    "红色",
    "粉色",
    "紫色",
    "深紫",
    "靛青",
    "蓝色",
    "青色",
    "青绿",
    "绿色",
    "黄色",
    "琥珀",
    "橙色",
    "棕色",
    "灰蓝",
    "樱花",
)

@Immutable
data class ThemeSettingsState(
    val colorMode: Int,
    val keyColor: Int,
    val paletteStyle: Int,
    val colorSpec: Int,
    val pureBlackBackground: Boolean,
    val liquidGlassEnabled: Boolean,
    val pageScale: Float,
    val predictiveBackEnabled: Boolean,
    val pagerGestureMode: Int,
)

@Immutable
data class ThemeSettingsActions(
    val onBack: () -> Unit,
    val onColorModeChange: (Int) -> Unit,
    val onKeyColorChange: (Int) -> Unit,
    val onPaletteStyleChange: (Int) -> Unit,
    val onColorSpecChange: (Int) -> Unit,
    val onPureBlackBackgroundChange: (Boolean) -> Unit,
    val onLiquidGlassChange: (Boolean) -> Unit,
    val onPageScaleChange: (Float) -> Unit,
    val onPredictiveBackEnabledChange: (Boolean) -> Unit,
    val onPagerGestureModeChange: (Int) -> Unit,
)

/**
 * 主题设置二级页。整页结构、设置项与文案照 KernelSU 的 `ColorPaletteScreenMiuix` 重做：
 *
 * 1. 顶部两张模式预览卡（浅色 / 深色），点按直接切模式，选中者描主题色边
 * 2. 主题卡片：跟随系统 / 启用 Monet 颜色 → Monet 打开后展开
 *    强调色 / 色彩风格 / 色彩标准 / 纯黑背景
 * 3. 「界面」组：模糊、界面缩放
 * 4. 「导航」组：预测性返回手势、页面切换手势
 *
 * 没搬过来的只有 KernelSU 自家才有的条目：「悬浮底栏」的 iOS 形态、导航栏角标、
 * 横移返回手势、模块描述最大行数 —— 本应用没有对应的功能，摆上去只会是假开关。
 */
@Composable
fun ThemeSettingsScreen(
    state: ThemeSettingsState,
    actions: ThemeSettingsActions,
) {
    val scrollBehavior = MiuixScrollBehavior()
    val listState = rememberLazyListState()
    val topBarOverlap by rememberTopBarOverlap(listState, scrollBehavior)
    val wide = shouldShowSplitPane()
    val colorMode = state.colorMode.takeIf { it in 0..5 } ?: ColorMode.SYSTEM
    val monetEnabled = isMonetColorMode(colorMode)
    val baseMode = if (monetEnabled) colorMode - ColorMode.MONET_SYSTEM else colorMode
    val isCmf = state.paletteStyle == ThemePaletteStyle.Cmf.ordinal

    BarBlurHost(enabled = state.liquidGlassEnabled) {
        val pageBackdrop = LocalPageBackdrop.current
        Scaffold(
            topBar = {
                GlassTopAppBar(
                    title = "主题设置",
                    isContentScrolled = topBarOverlap,
                    backdrop = pageBackdrop,
                    progressiveBlur = true,
                    expandable = !wide,
                    scrollBehavior = scrollBehavior,
                    navigationIcon = { GlassBackButton(onBack = actions.onBack) },
                )
            },
        ) { innerPadding ->
            BarBackdropContent(modifier = Modifier.fillMaxSize()) {
                val showScaleDialog = rememberSaveable { mutableStateOf(false) }
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .scrollEndHaptic()
                        // 顶栏的浮动玻璃读 scrollBehavior 的滚动/回弹偏移，短页面下拉也能显形
                        .overScrollTopAppBar(scrollBehavior)
                        .nestedScroll(scrollBehavior.nestedScrollConnection),
                    contentPadding = PaddingValues(
                        top = innerPadding.calculateTopPadding(),
                        bottom = innerPadding.calculateBottomPadding() + 12.dp,
                    ),
                    overscrollEffect = null,
                ) {
                    item(key = "themePreviews") {
                        ThemeModePreviews(
                            state = state,
                            colorMode = colorMode,
                            monetEnabled = monetEnabled,
                            wide = wide,
                            onSetBaseMode = { base ->
                                actions.onColorModeChange(if (monetEnabled) base + ColorMode.MONET_SYSTEM else base)
                            },
                        )
                    }

                    item(key = "themePreferences") {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                        ) {
                            val isDark = resolveDarkTheme(colorMode, isSystemInDarkTheme())
                            val isSystem = baseMode == ColorMode.SYSTEM
                            SwitchPreference(
                                title = "跟随系统",
                                checked = isSystem,
                                onCheckedChange = { followSystem ->
                                    val nextBase = if (followSystem) {
                                        ColorMode.SYSTEM
                                    } else if (isDark) {
                                        ColorMode.DARK
                                    } else {
                                        ColorMode.LIGHT
                                    }
                                    actions.onColorModeChange(
                                        if (monetEnabled) nextBase + ColorMode.MONET_SYSTEM else nextBase,
                                    )
                                },
                            )
                            SwitchPreference(
                                title = "启用 Monet 颜色",
                                checked = monetEnabled,
                                onCheckedChange = { enabled ->
                                    actions.onColorModeChange(
                                        if (enabled) baseMode + ColorMode.MONET_SYSTEM else baseMode,
                                    )
                                },
                            )
                            AnimatedVisibility(visible = monetEnabled) {
                                Column {
                                    GlassDropdownPreference(
                                        backdrop = LocalPageBackdrop.current,
                                        title = "强调色",
                                        items = KeyColorLabels,
                                        selectedIndex = KeyColorValues.indexOf(state.keyColor)
                                            .takeIf { it >= 0 } ?: 0,
                                        onSelectedIndexChange = { index ->
                                            actions.onKeyColorChange(KeyColorValues[index])
                                        },
                                    )
                                    val styles = ThemePaletteStyle.entries
                                    GlassDropdownPreference(
                                        backdrop = LocalPageBackdrop.current,
                                        title = "色彩风格",
                                        items = styles.map { it.name },
                                        selectedIndex = state.paletteStyle.coerceIn(0, styles.lastIndex),
                                        onSelectedIndexChange = { index ->
                                            actions.onPaletteStyleChange(index)
                                        },
                                    )
                                    val specs = if (isCmf) {
                                        listOf("Spec2026")
                                    } else {
                                        ThemeColorSpec.entries.map { it.name }
                                    }
                                    GlassDropdownPreference(
                                        backdrop = LocalPageBackdrop.current,
                                        title = "色彩标准",
                                        items = specs,
                                        selectedIndex = if (isCmf) {
                                            0
                                        } else {
                                            state.colorSpec.coerceIn(0, ThemeColorSpec.entries.lastIndex)
                                        },
                                        enabled = !isCmf,
                                        onSelectedIndexChange = { index ->
                                            if (!isCmf) actions.onColorSpecChange(index)
                                        },
                                    )
                                    SwitchPreference(
                                        title = "纯黑背景",
                                        summary = "深色模式下使用纯黑背景",
                                        checked = state.pureBlackBackground,
                                        onCheckedChange = actions.onPureBlackBackgroundChange,
                                    )
                                }
                            }
                        }
                    }

                    item(key = "interface") {
                        ThemeSettingsGroup(title = "界面") {
                            SwitchPreference(
                                title = "模糊",
                                summary = "启用顶栏和底栏的模糊效果",
                                checked = state.liquidGlassEnabled,
                                onCheckedChange = actions.onLiquidGlassChange,
                            )
                            var sliderValue by remember(state.pageScale) { mutableFloatStateOf(state.pageScale) }
                            ArrowPreference(
                                title = "界面缩放",
                                summary = "调整全局显示比例",
                                endActions = {
                                    Text(
                                        text = "${(sliderValue * 100).toInt()}%",
                                        color = colorScheme.onSurfaceVariantActions,
                                        fontSize = textStyles.body2.fontSize,
                                    )
                                },
                                onClick = { showScaleDialog.value = true },
                                holdDownState = showScaleDialog.value,
                                bottomAction = {
                                    Slider(
                                        value = sliderValue,
                                        onValueChange = { sliderValue = it },
                                        onValueChangeFinished = { actions.onPageScaleChange(sliderValue) },
                                        valueRange = 0.8f..1.1f,
                                        showKeyPoints = true,
                                        keyPoints = listOf(0.8f, 0.9f, 1f, 1.1f),
                                        magnetThreshold = 0.01f,
                                        hapticEffect = SliderDefaults.SliderHapticEffect.Step,
                                    )
                                },
                            )
                        }
                    }

                    item(key = "navigation") {
                        ThemeSettingsGroup(title = "导航") {
                            SwitchPreference(
                                title = "预测性返回手势",
                                summary = "启用对预测性返回手势的支持",
                                checked = state.predictiveBackEnabled,
                                onCheckedChange = actions.onPredictiveBackEnabledChange,
                            )
                            GlassDropdownPreference(
                                backdrop = LocalPageBackdrop.current,
                                title = "页面切换手势",
                                items = listOf("默认", "跨轴拦截"),
                                selectedIndex = state.pagerGestureMode.coerceIn(0, 1),
                                onSelectedIndexChange = actions.onPagerGestureModeChange,
                            )
                        }
                    }
                }

                ScaleDialog(
                    show = showScaleDialog.value,
                    onDismissRequest = { showScaleDialog.value = false },
                    volumeState = { state.pageScale },
                    onVolumeChange = actions.onPageScaleChange,
                )
            }
        }
    }
}

/**
 * 顶部两张模式预览卡（浅色 / 深色）。选中者的外框与标题用主题色（同 KernelSU）。
 * 预览卡里的配色在 Monet 打开时按当前参数现算，关闭时走默认的蓝色渐变插画。
 */
@Composable
private fun ThemeModePreviews(
    state: ThemeSettingsState,
    colorMode: Int,
    monetEnabled: Boolean,
    wide: Boolean,
    onSetBaseMode: (Int) -> Unit,
) {
    val isDark = resolveDarkTheme(colorMode, isSystemInDarkTheme())
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 12.dp, top = 8.dp, end = 12.dp, bottom = 12.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        ThemeModePreview(
            title = "浅色",
            dark = false,
            wide = wide,
            colors = rememberPreviewColors(
                monetEnabled = monetEnabled,
                keyColor = state.keyColor,
                paletteStyle = state.paletteStyle,
                colorSpec = state.colorSpec,
                dark = false,
                pureBlackBackground = false,
            ),
            selected = !isDark,
            onClick = { onSetBaseMode(ColorMode.LIGHT) },
            modifier = Modifier.weight(1f),
        )
        ThemeModePreview(
            title = "深色",
            dark = true,
            wide = wide,
            colors = rememberPreviewColors(
                monetEnabled = monetEnabled,
                keyColor = state.keyColor,
                paletteStyle = state.paletteStyle,
                colorSpec = state.colorSpec,
                dark = true,
                pureBlackBackground = state.pureBlackBackground,
            ),
            selected = isDark,
            onClick = { onSetBaseMode(ColorMode.DARK) },
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ThemeModePreview(
    title: String,
    dark: Boolean,
    wide: Boolean,
    colors: Colors?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = colorScheme.primary
    Card(
        modifier = modifier.selectable(
            selected = selected,
            interactionSource = null,
            indication = null,
            role = Role.RadioButton,
            onClick = onClick,
        ),
        cornerRadius = 26.dp,
        insideMargin = PaddingValues(bottom = 6.dp),
        colors = CardDefaults.defaultColors(color = Color.Transparent),
    ) {
        ThemeModeIllustration(
            dark = dark,
            wide = wide,
            colors = colors,
            modifier = Modifier
                .fillMaxWidth()
                .squircleBorder(3.dp, if (selected) accent else Color.Transparent, 26.dp)
                .padding(6.dp),
        )
        Text(
            text = title,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            color = if (selected) accent else colorScheme.onSurfaceSecondary,
            style = textStyles.body2,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
        )
    }
}

/** 预览卡里的手机界面插画（与 KernelSU 的 `ThemeModeIllustration` 同一套坐标）。 */
@Composable
private fun ThemeModeIllustration(dark: Boolean, wide: Boolean, colors: Colors?, modifier: Modifier = Modifier) {
    val gradient = remember { Brush.verticalGradient(listOf(Color(0xFF406EFF), Color(0xFF55B9FA))) }
    val panelColor = if (dark) Color.Black.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.2f)
    val lineColor = if (dark) Color.White.copy(alpha = 0.35f) else Color(0xFF285ABC).copy(alpha = 0.6f)
    Canvas(
        modifier = modifier
            .aspectRatio(if (wide) 2f else 1f)
            .squircleClip(20.dp),
    ) {
        if (colors == null) drawRect(brush = gradient) else drawRect(color = colors.background)

        val illustrationWidth = size.width * if (wide) 0.7f else 1f
        val start = (size.width - illustrationWidth) / 2f
        val unitX = illustrationWidth / 680f
        val unitY = size.height / 680f
        val cornerUnit = minOf(unitX, unitY)
        repeat(2) { panel ->
            val top = 148f + 208f * panel
            val containerColor = if (panel == 0) colors?.secondaryContainerVariant else colors?.surfaceContainer
            val contentColor = if (panel == 0) colors?.onSecondaryContainerVariant else colors?.onSurfaceContainer
            drawRoundRect(
                color = containerColor ?: panelColor,
                topLeft = Offset(start + 48f * unitX, top * unitY),
                size = Size(584f * unitX, 176f * unitY),
                cornerRadius = CornerRadius(44f * cornerUnit),
            )
            repeat(2) { line ->
                drawRoundRect(
                    color = contentColor ?: lineColor,
                    topLeft = Offset(start + 112f * unitX, (top + 52f + 48f * line) * unitY),
                    size = Size((if (line == 0) 460f else 312f) * unitX, 24f * unitY),
                    cornerRadius = CornerRadius(12f * cornerUnit),
                )
            }
        }
    }
}

@Composable
private fun ThemeSettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column {
        SmallTitle(text = title)
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, bottom = 6.dp),
            content = content,
        )
    }
}

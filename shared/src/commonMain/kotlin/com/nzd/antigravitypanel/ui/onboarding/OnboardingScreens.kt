/**
 * 引导的设置页（版权及免责声明 / 基础设置 / 账号登录 / 完成页）。
 *
 * 布局、字号、间距、卡片与按钮全部照 NexioSchedule 的 OOBE 设置页移植：
 * - 普通页骨架 `StandardPage`：62dp → 70dp Lottie 插图 → 32sp 标题 + 14sp 说明 → 卡片内容
 * - 卡片走 NexioUI `Card`（20dp 连续圆角），开关走 NexioUI `SwitchPreference`
 * - 底部主按钮走 NexioUI `TextButton`（连续胶囊 + 模糊投影 + 柔光玻璃）
 * - 完成页标题由 HyperOS 光场着色器画字标，说明文字落在同一位置
 */
package com.nzd.antigravitypanel.ui.onboarding

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.haooz.nexioui.card.Card
import com.haooz.nexioui.checkbox.Checkbox
import com.haooz.nexioui.checkbox.CheckboxDefaults
import com.haooz.nexioui.icon.NexioIcons
import com.haooz.nexioui.icon.extended.ChevronBackward
import com.haooz.nexioui.iconbutton.IconButton
import com.haooz.nexioui.pressfeedback.SinkFeedback
import com.haooz.nexioui.switchpreference.SwitchPreference
import com.haooz.nexioui.text.NexioText
import com.haooz.nexioui.textbutton.TextButton
import com.haooz.nexioui.window.isTabletWidth
import com.haooz.softglass.backdrop.GlassBackdrop
import com.haooz.softglass.platform.isRenderEffectSupported
import com.haooz.softglass.shape.ContinuousRoundedRectangle
import com.nzd.antigravitypanel.data.yyb.YYB_LOGIN_TITLE
import com.nzd.antigravitypanel.resources.Res
import com.nzd.antigravitypanel.resources.hyperos_check
import com.nzd.antigravitypanel.ui.about.DISCLAIMER_LINES
import com.nzd.antigravitypanel.ui.theme.isMonetColorMode
import com.nzd.antigravitypanel.ui.theme.monetToggledColorMode
import io.github.alexzhirkevich.compottie.Lottie
import io.github.alexzhirkevich.compottie.LottieCompositionSpec
import io.github.alexzhirkevich.compottie.rememberLottieComposition
import io.github.alexzhirkevich.compottie.rememberLottiePainter
import org.jetbrains.compose.resources.painterResource

/** 引导页正文配色：浅色渐变底，固定黑字。 */
internal val TitleColor = Color(0xFF000000)
internal val SummaryColor = Color(0x66000000)

/** 底色对应的实色（渐变中间那一档）：完成页把渐变让给流光后，下面还得垫一层不透明的实色。 */
internal val OobeBackgroundBase = Color(0xFFEFF6FF)

/** 账号登录页标题下方的小字提示，文案由产品给定，逐字照抄勿改。 */
internal const val ONBOARDING_LOGIN_HINT =
    "Cookie 加密保存在本机，不会上传到任何服务器；退出登录只删除本机凭证，已经累积的对局不受影响。若要删除本地数据请前往设置页手动删除。"

/** 与 Nexio 主界面 tab 转场同一套参数（TabletTabTransitionSpec）：旧页 1.0→0.98，新页 0.98→1.0，模糊 8dp，270ms。 */
internal object OobePageTransitionSpec {
    const val SCALE_MIN = 0.98f
    const val MAX_BLUR_DP = 8f
    const val DURATION_MS = 270
}

/** 设置页的四种页面形态。 */
internal enum class OobeKind { Terms, Basics, Login, Finish }

/** 引导中的一页。 */
internal class OobeStep(
    /** `files/lottie` 下的素材名（不含扩展名）；空串表示无插图。 */
    val asset: String,
    val title: String,
    val desc: String,
    val kind: OobeKind,
)

internal val TermsStep = OobeStep(
    "terms",
    "版权及免责声明",
    "请先阅读并同意以下声明，再继续使用本应用。",
    OobeKind.Terms,
)

internal val BasicStep = OobeStep(
    "basic_settings",
    "基础设置",
    "以下选项会作为应用的初始偏好，之后随时可以在设置里修改。",
    OobeKind.Basics,
)

internal val LoginStep = OobeStep(
    "mi_account",
    "账号登录",
    ONBOARDING_LOGIN_HINT,
    OobeKind.Login,
)

internal val FinishStep = OobeStep(
    "",
    "反重力数据面板",
    "设置已完成，开始查看你的战绩吧。",
    OobeKind.Finish,
)

/** 设置页的页序。 */
internal val SetupSteps = listOf(TermsStep, BasicStep, LoginStep, FinishStep)

/**
 * OOBE 左右留白：手机沿用各元素的原值，平板按屏宽渐进加大
 * 600dp 以下不动，600～1200dp 渐进增加最多 216dp
 */
@Composable
internal fun oobeHorizontalPadding(base: Dp): Dp {
    if (!isTabletWidth()) return base
    val density = LocalDensity.current.density
    val widthPx = LocalWindowInfo.current.containerSize.width
    val widthDp = if (widthPx > 0 && density > 0f) widthPx / density else 0f
    val extra = ((widthDp - 600f).coerceIn(0f, 600f) / 600f * 216f).dp
    return base + extra
}

/**
 * 切页中的一页：旧页缩到 0.98、模糊升起、淡出；新页反向淡入。
 */
@Composable
internal fun OobeStepPage(
    step: OobeStep,
    old: Boolean,
    progress: () -> Float,
    blurSupported: Boolean,
    playLottie: Boolean,
    modifier: Modifier = Modifier,
    agreed: Boolean = false,
    onAgreedChange: (Boolean) -> Unit = {},
    colorMode: Int = 0,
    blurEnabled: Boolean = true,
    predictiveBackEnabled: Boolean = true,
    onColorModeChange: (Int) -> Unit = {},
    onBlurChange: (Boolean) -> Unit = {},
    onPredictiveBackChange: (Boolean) -> Unit = {},
    loggedIn: Boolean = false,
    accountName: String? = null,
    onOpenScanner: () -> Unit = {},
    onOpenYybLogin: () -> Unit = {},
    onPickHar: () -> Unit = {},
    onOpenManualCookie: () -> Unit = {},
) {
    // 完成页由光场和说明文字单独绘制，不给空正文挂全屏缩放、模糊层。
    if (step.kind == OobeKind.Finish) return
    Box(
        modifier = modifier
            .fillMaxSize()
            // 新页压在旧页之上，交叉时不被旧页盖住
            .zIndex(if (old) 0f else 1f)
            .graphicsLayer {
                val p = progress()
                val min = OobePageTransitionSpec.SCALE_MIN
                alpha = if (old) 1f - p else p
                val scale = if (old) 1f + (min - 1f) * p else min + (1f - min) * p
                scaleX = scale
                scaleY = scale
                val blurDp = OobePageTransitionSpec.MAX_BLUR_DP * if (old) p else (1f - p)
                renderEffect = if (blurSupported && blurDp > 0.01f) {
                    val blurPx = blurDp.dp.toPx()
                    BlurEffect(null, blurPx, blurPx, TileMode.Clamp)
                } else {
                    null
                }
            },
    ) {
        OobeStepContent(
            page = step,
            playLottie = playLottie,
            agreed = agreed,
            onAgreedChange = onAgreedChange,
            colorMode = colorMode,
            blurEnabled = blurEnabled,
            predictiveBackEnabled = predictiveBackEnabled,
            onColorModeChange = onColorModeChange,
            onBlurChange = onBlurChange,
            onPredictiveBackChange = onPredictiveBackChange,
            loggedIn = loggedIn,
            accountName = accountName,
            onOpenScanner = onOpenScanner,
            onOpenYybLogin = onOpenYybLogin,
            onPickHar = onPickHar,
            onOpenManualCookie = onOpenManualCookie,
        )
    }
}

/** 设置页里单页的正文。 */
@Composable
private fun OobeStepContent(
    page: OobeStep,
    playLottie: Boolean,
    agreed: Boolean,
    onAgreedChange: (Boolean) -> Unit,
    colorMode: Int,
    blurEnabled: Boolean,
    predictiveBackEnabled: Boolean,
    onColorModeChange: (Int) -> Unit,
    onBlurChange: (Boolean) -> Unit,
    onPredictiveBackChange: (Boolean) -> Unit,
    loggedIn: Boolean,
    accountName: String?,
    onOpenScanner: () -> Unit,
    onOpenYybLogin: () -> Unit,
    onPickHar: () -> Unit,
    onOpenManualCookie: () -> Unit,
) {
    when (page.kind) {
        OobeKind.Terms -> StandardPage(
            step = page,
            playLottie = playLottie,
            content = { TermsDisclaimerCard() },
        )

        OobeKind.Basics -> StandardPage(
            step = page,
            playLottie = playLottie,
            content = {
                BasicSettingsCard(
                    colorMode = colorMode,
                    blurEnabled = blurEnabled,
                    predictiveBackEnabled = predictiveBackEnabled,
                    onColorModeChange = onColorModeChange,
                    onBlurChange = onBlurChange,
                    onPredictiveBackChange = onPredictiveBackChange,
                )
            },
        )

        OobeKind.Login -> StandardPage(
            step = page,
            playLottie = playLottie,
            content = {
                LoginOptions(
                    loggedIn = loggedIn,
                    accountName = accountName,
                    onOpenScanner = onOpenScanner,
                    onOpenYybLogin = onOpenYybLogin,
                    onPickHar = onPickHar,
                    onOpenManualCookie = onOpenManualCookie,
                )
            },
        )

        // 完成页字标由光场 shader 绘制，这里不画内容
        OobeKind.Finish -> Unit
    }
}

/**
 * 完成页说明文字：字标由光场 shader 画（与欢迎页同一套），中心在 41%，
 * 行高约 47dp，说明落在字标下方。坐标按整屏算，不吃安全区。
 *
 * @param progress 切页进度，整页按它淡入
 */
@Composable
internal fun OobeFinishHero(
    desc: String,
    progress: () -> Float,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        NexioText(
            text = desc,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = maxHeight * 0.41f + 13.dp + 74.dp)
                .padding(horizontal = oobeHorizontalPadding(32.dp))
                // 淡入层只包文字，不为一行说明合成整屏。
                .graphicsLayer { alpha = progress() },
            fontSize = 14.sp,
            lineHeight = 20.sp,
            textAlign = TextAlign.Center,
            color = SummaryColor,
        )
    }
}

/** 协议页正文：免责声明三条，装在 Nexio 同款白色圆角卡片里。 */
@Composable
private fun TermsDisclaimerCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        insideMargin = PaddingValues(horizontal = 18.dp, vertical = 16.dp),
    ) {
        DISCLAIMER_LINES.forEachIndexed { index, line ->
            if (index > 0) Spacer(Modifier.height(10.dp))
            NexioText(
                text = line,
                fontSize = 14.sp,
                lineHeight = 21.sp,
                color = Color(0xE6000000),
            )
        }
    }
}

/**
 * 协议页底部的同意行：复选框 + 文案整体居中，贴在「继续」按钮上方。
 * 与 Nexio 一致：整行只由复选框响应点击。
 */
@Composable
internal fun TermsAgreeRow(
    agreed: Boolean,
    onAgreedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = oobeHorizontalPadding(18.dp)),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(
            state = if (agreed) ToggleableState.On else ToggleableState.Off,
            onClick = { onAgreedChange(!agreed) },
            colors = CheckboxDefaults.colors(
                uncheckedBackgroundColor = Color(0xFFF2F2F2),
                uncheckedForegroundColor = SummaryColor,
            ),
        )
        Spacer(Modifier.width(8.dp))
        NexioText(
            text = "我已阅读并同意《版权及免责声明》",
            fontSize = 14.sp,
            lineHeight = 20.sp,
            color = TitleColor,
        )
    }
}

/**
 * 基础设置：Monet / 模糊 / 预测性返回手势三个开关，放进 Nexio 同款白色卡片。
 * 所有开关立即写盘——引导里改的就是真实偏好，不是草稿。
 */
@Composable
private fun BasicSettingsCard(
    colorMode: Int,
    blurEnabled: Boolean,
    predictiveBackEnabled: Boolean,
    onColorModeChange: (Int) -> Unit,
    onBlurChange: (Boolean) -> Unit,
    onPredictiveBackChange: (Boolean) -> Unit,
) {
    Card(modifier = Modifier.fillMaxWidth()) {
        SwitchPreference(
            checked = isMonetColorMode(colorMode),
            onCheckedChange = { enabled ->
                onColorModeChange(monetToggledColorMode(colorMode, enabled))
            },
            title = "启用 Monet 颜色",
            summary = "使用系统壁纸取色为主界面配色",
        )
        SwitchPreference(
            checked = blurEnabled,
            onCheckedChange = onBlurChange,
            title = "模糊",
            summary = "启用顶栏和底栏的模糊效果",
        )
        SwitchPreference(
            checked = predictiveBackEnabled,
            onCheckedChange = onPredictiveBackChange,
            title = "预测性返回手势",
            summary = "启用对预测性返回手势的支持",
        )
    }
}

/**
 * 账号登录页：版式照 Nexio 的设置语言页 —— 几张 60dp 高的白色圆角卡片纵向排开，
 * 已登录时最上面多一条带对勾的「已登录」卡（对应语言页的选中态）。
 */
@Composable
private fun LoginOptions(
    loggedIn: Boolean,
    accountName: String?,
    onOpenScanner: () -> Unit,
    onOpenYybLogin: () -> Unit,
    onPickHar: () -> Unit,
    onOpenManualCookie: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(CardGap),
    ) {
        if (loggedIn) {
            LoginRowContent(
                label = if (accountName != null) "已登录：$accountName" else "已登录",
                selected = true,
                onClick = null,
            )
        }
        LoginRowContent(label = "扫码登录", selected = false, onClick = onOpenScanner)
        LoginRowContent(
            label = YYB_LOGIN_TITLE,
            selected = false,
            onClick = onOpenYybLogin,
            // 统一后的名称较长，17sp 在 60dp 卡片里会折行；缩到 14sp 保证单行。
            fontSize = 14.sp,
        )
        LoginRowContent(label = "导入 HAR", selected = false, onClick = onPickHar)
        LoginRowContent(label = "手动输入 Cookie", selected = false, onClick = onOpenManualCookie)
    }
}

/** 登录方式行：与 Nexio 语言行完全同一套外观（60dp 高、圆角 20dp、17sp 文案、选中时右侧蓝对勾）。 */
@Composable
private fun LoginRowContent(
    label: String,
    selected: Boolean,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    fontSize: TextUnit = CardTextSize,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(CardHeight)
            .activationGlass()
            .then(
                if (onClick != null) {
                    Modifier
                        .clip(CardShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = remember { SinkFeedback() },
                            onClick = onClick,
                        )
                } else {
                    Modifier
                },
            )
            .padding(horizontal = CardPaddingH),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NexioText(
            text = label,
            color = Color(0xFF1A1A1A),
            fontSize = fontSize,
            modifier = Modifier.weight(1f),
        )
        if (selected) {
            Image(
                painter = painterResource(Res.drawable.hyperos_check),
                contentDescription = null,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/** 顶栏：与设置语言页同一颗液态玻璃返回键，56dp 高、左侧 16dp。 */
@Composable
internal fun OobeActionBar(
    showBack: Boolean,
    backdrop: GlassBackdrop,
    onBack: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showBack) {
            IconButton(
                onClick = onBack,
                backdrop = backdrop,
                icon = NexioIcons.ChevronBackward,
                contentDescription = "返回",
                iconSize = 24.dp,
                iconOffset = DpOffset(x = (-2).dp, y = 0.dp),
                iconTint = Color(0xE6000000),
                performHapticFeedback = false,
            )
        }
    }
}

/** 底部主按钮：Nexio 的液态玻璃文字按钮，通栏、左右 28dp、距底 38dp、最小高度 50dp。 */
@Composable
internal fun OobePrimaryButton(
    text: String,
    backdrop: GlassBackdrop,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    primary: Boolean = true,
    fillColor: Color? = null,
    textColor: Color? = null,
) {
    TextButton(
        text = text,
        onClick = onClick,
        backdrop = backdrop,
        enabled = enabled,
        primary = primary,
        fillColor = fillColor,
        textColor = textColor,
        minHeight = 50.dp,
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = oobeHorizontalPadding(28.dp))
            .padding(bottom = 38.dp),
    )
}

/** 普通页骨架：62dp 留白 → 70dp 插图 → 标题块 → 内容区。 */
@Composable
private fun StandardPage(
    step: OobeStep,
    playLottie: Boolean,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // 与设置语言页对齐的起点留白；此 Column 在 safeDrawing 内，状态栏与顶栏高度已扣除，故为 62dp。
        Spacer(Modifier.height(62.dp))
        // 固定占位：Lottie 异步解析，解析完前什么都不画；让它自己撑开会让整页跳一下
        Box(Modifier.size(70.dp)) {
            if (step.asset.isNotEmpty()) {
                HyperLottie(
                    asset = step.asset,
                    modifier = Modifier.fillMaxSize(),
                    active = playLottie,
                )
            }
        }
        Spacer(Modifier.height(10.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 96.dp)
                .padding(horizontal = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            NexioText(
                text = step.title,
                fontSize = 32.sp,
                lineHeight = 42.sp,
                fontWeight = FontWeight.Medium,
                fontFamily = FontFamily.SansSerif,
                textAlign = TextAlign.Center,
                color = Color(0xE6000000),
            )
            Spacer(Modifier.height(6.dp))
            NexioText(
                text = step.desc,
                modifier = Modifier.padding(horizontal = 16.dp),
                fontSize = 14.sp,
                lineHeight = 20.sp,
                textAlign = TextAlign.Center,
                color = SummaryColor,
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                // 各页卡片左右 28dp 起，宽屏按 OOBE 同一口径渐进加大
                .padding(horizontal = oobeHorizontalPadding(28.dp)),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(20.dp))
            content()
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Lottie JSON 文本缓存：切页回来不重复读资源。 */
private object LottieJson {
    private val cache = mutableMapOf<String, String>()

    suspend fun load(asset: String): String {
        cache[asset]?.let { return it }
        val text = Res.readBytes("files/lottie/$asset.json").decodeToString()
        cache[asset] = text
        return text
    }
}

/**
 * 原样播放 APK 里的 Lottie 素材，只播一次并停在末帧。
 * @param active 页面露脸前保持 false，避免组合时即播完、露出时只剩静止末帧；翻回 true 会重播。
 */
@Composable
internal fun HyperLottie(
    asset: String,
    modifier: Modifier = Modifier,
    active: Boolean = true,
) {
    val json by produceState<String?>(initialValue = null, asset) {
        value = runCatching { LottieJson.load(asset) }.getOrNull()
    }
    val text = json ?: return

    val composition by rememberLottieComposition(LottieCompositionSpec.JsonString(text))
    val painter = rememberLottiePainter(
        composition = composition,
        isPlaying = active,
        // 返回再进来要重播，不能接着上次停下的末帧
        restartOnPlay = true,
        iterations = 1,
        useCompositionFrameRate = true,
        // 动画里的图层会画到合成边界之外，默认会被裁掉
        clipToCompositionBounds = false,
    )
    Lottie(
        painter = painter,
        contentDescription = null,
        modifier = modifier,
        contentScale = ContentScale.Fit,
    )
}

// ===== 语言页卡片材质（照 Nexio HyperOSActivationScreen 的常量与 activationGlass）=====

/** list_item_min_height / miuix_theme_radius_medium：卡片 60dp、圆角 20dp。 */
private val CardHeight = 60.dp
private val CardRadius = 20.dp
private val CardPaddingH = 18.dp
private val CardGap = 8.dp
private val GlassStroke = 0.7.dp
private val CardTextSize = 17.sp

/** 玻璃降级底色与形变起点共用，卡片沿用 Provision 浅色材质。 */
private val CardTint = Color(0xD9FFFFFF)
private val CardShape = ContinuousRoundedRectangle(CardRadius)

/** 半透明白卡 + 圆角描边（language 列表项 / 登录方式行共用）。 */
private fun Modifier.activationGlass(progress: () -> Float = { 1f }): Modifier = drawWithCache {
    val cardHeight = CardHeight.toPx()
    val cardRadius = CardRadius.toPx()
    val stroke = Stroke(GlassStroke.toPx())
    val inset = stroke.width / 2f
    val center = Offset(size.width / 2f, size.height / 2f)
    val radius = size.height.coerceAtMost(cardHeight) / 2f
    val light = Offset(radius * 0.866f, radius * 0.866f)
    val rim = Brush.linearGradient(
        colors = listOf(Color.White.copy(alpha = 0.2f), Color.White),
        start = center - light,
        end = center + light,
    )
    onDrawBehind {
        val t = progress()
        val w = size.width
        val h = size.height
        drawRoundRect(CardTint.copy(alpha = CardTint.alpha * t), Offset(0f, 0f), Size(w, h), CornerRadius(cardRadius))
        drawRoundRect(
            brush = rim,
            topLeft = Offset(inset, inset),
            size = Size(w - stroke.width, h - stroke.width),
            cornerRadius = CornerRadius(cardRadius - inset),
            style = stroke,
        )
    }
}

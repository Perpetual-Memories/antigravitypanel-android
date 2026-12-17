/**
 * 开始页（HyperOS 4 激活引导复刻）：实时网格光场 + 边缘光照字标 + 圆形液态玻璃箭头按钮。
 *
 * 光场与字标的时间线 1:1 照 NexioSchedule 的 HyperOSActivationScreen：
 * 入场弹簧、波纹揭示、光环扩散、字标入场（延迟 300ms）、按钮延迟 700ms 弹入；
 * 点按钮后：字标带模糊退场、光场白化收束、按钮淡出，同时下一页由上层滑入。
 */
package com.nzd.antigravitypanel.ui.onboarding

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.haooz.nexioui.iconbutton.IconButton
import com.haooz.nexioui.material.NexioMaterial
import com.haooz.nexioui.motion.OobeQuartOutEasing
import com.haooz.softglass.backdrop.backdrops.layerBackdrop
import com.haooz.softglass.backdrop.backdrops.rememberCanvasBackdrop
import com.haooz.softglass.backdrop.backdrops.rememberLayerBackdrop
import com.haooz.softglass.glass.BrightLargeTone
import com.haooz.softglass.glass.NoneFill
import com.haooz.softglass.platform.isRuntimeShaderEffectSupported
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

// ===== 反编译常量（HyperOS Provision 引导）=====
/** morph_button_height：圆形按钮 96dp。 */
private val ButtonSize = 96.dp

/** 圆形按钮中心距屏幕底部（数字键盘安全区内）。 */
private val ButtonCenterFromBottom = 148.dp

/** 整条欢迎页过渡时间线 1500ms。 */
internal const val WELCOME_TRANSITION_MILLIS = 1500

/** AnimationConfig.eION_PORTAL = PathInterpolator(0.32, 0.94, 0.6, 1.0)。 */
internal val IonPortalEasing = CubicBezierEasing(0.32f, 0.94f, 0.6f, 1f)

/** FolmeEase.quadOut：1-(1-t)^2（AdmissionAnimator 的波纹/光环）。 */
private val QuadOutEasing = Easing { t -> 1f - (1f - t) * (1f - t) }

/** 玻璃降级底色与形变起点共用，语言卡片沿用 Provision 浅色材质。 */
private val ButtonTint = Color(0x66FFFFFF)

/** 引导页底色渐变（Nexio 的 OobeBackgroundBrush 原值）。 */
internal val OobeBackgroundBrush = Brush.verticalGradient(
    listOf(Color(0xFFE3EEFF), Color(0xFFEFF6FF), Color(0xFFF8FBFF)),
)

/**
 * 开始页宿主。它同时负责把下一页（[content]）盖在光场之上：
 * 退场期间光场白化淡出、字标退场，而 [content] 由调用方按 [progress] 驱动滑入。
 *
 * @param progress 离场时钟 0→1（0 = 欢迎页静止；0→1 = 线性 1500ms 过渡）
 * @param leaving 是否已点按钮开始离场
 * @param onStart 点圆形玻璃按钮
 */
@Composable
internal fun OnboardingWelcomeStage(
    progress: () -> Float,
    leaving: Boolean,
    onStart: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit = {},
) {
    val backdrop = remember { HyperOSBackdropState() }
    val buttonEnter = remember { Animatable(0f) }
    val glassBackdrop = rememberLayerBackdrop()
    // 按钮阴影/焦散用的底色兜底采样（不支持实时柔光玻璃时）
    val canvasButtonBackdrop = rememberCanvasBackdrop { drawRect(ButtonTint) }
    val liveButton = NexioMaterial.glassEffectsEnabled() && isRuntimeShaderEffectSupported()

    BoxWithConstraints(modifier = modifier.fillMaxSize().background(Color(0xFFFFFFFF))) {
        val screenW = maxWidth
        val screenH = maxHeight
        val density = LocalDensity.current
        // LogoOverlayView.dpToRefUnitsY(-199dp)：以 2608 高为参考的像素偏移。
        val logoExitTarget = (-199f * 2608f) / screenH.value

        // ---- 1:1 还原 AdmissionAnimator.start() 的时间线 ----
        LaunchedEffect(Unit) {
            // lightProgress：spring(0.9, 0.6)
            launch {
                // FolmeEase.spring(0.9, 0.6)：ω₀=2π/0.6 → stiffness=ω₀²
                animate(0f, 1f, animationSpec = spring(dampingRatio = 0.9f, stiffness = 109.6622f)) { value, _ ->
                    backdrop.lightProgress = value
                }
            }
            // rippleMask：quadOut(1000/850)，两条均延后 120ms 起，让光场底色先亮一瞬。
            launch {
                kotlinx.coroutines.delay(120.milliseconds)
                animate(0f, 1f, animationSpec = tween(1000, easing = QuadOutEasing)) { value, _ ->
                    backdrop.rippleProgress = value
                }
            }
            launch {
                kotlinx.coroutines.delay(120.milliseconds)
                animate(0f, 1f, animationSpec = tween(850, easing = QuadOutEasing)) { value, _ ->
                    backdrop.rippleOpacity = value
                }
            }
            // rippleWave：quadOut(2000/1800) delay 150，目标 1.2 / 0.8
            launch {
                kotlinx.coroutines.delay(150.milliseconds)
                animate(0f, 1.2f, animationSpec = tween(2000, easing = QuadOutEasing)) { value, _ ->
                    backdrop.waveProgress = value
                }
            }
            launch {
                kotlinx.coroutines.delay(150.milliseconds)
                animate(0f, 0.8f, animationSpec = tween(1800, easing = QuadOutEasing)) { value, _ ->
                    backdrop.waveOpacity = value
                }
            }
            // 光环中心 0.4425 → 0.5：spring(0.9, 0.9) delay 300
            launch {
                kotlinx.coroutines.delay(300.milliseconds)
                // FolmeEase.spring(0.9, 0.9)：stiffness=(2π/0.9)²
                animate(0.4425f, 0.5f, animationSpec = spring(dampingRatio = 0.9f, stiffness = 48.7383f)) { value, _ ->
                    backdrop.waveCenterY = value
                }
            }
            // 字标入场：spring(0.9, 0.9) delay 300，opacity 0→1 / scale 0.848→1 / Y 234→0
            launch {
                kotlinx.coroutines.delay(300.milliseconds)
                animate(0f, 1f, animationSpec = spring(dampingRatio = 0.9f, stiffness = 48.7383f)) { value, _ ->
                    backdrop.logoOpacity = value
                    backdrop.logoScale = 0.848f + (1f - 0.848f) * value
                    backdrop.logoYRef = 234f * (1f - value)
                }
            }
        }
        // scheduleButtonEnter(700)：700ms 后 alpha 0→1、scale 0.8→1，spring(0.9, 0.78)
        LaunchedEffect(Unit) {
            kotlinx.coroutines.delay(700.milliseconds)
            buttonEnter.animateTo(
                1f,
                spring(dampingRatio = 0.9f, stiffness = 64.888f),
            )
        }

        // 点按钮后的字标退场：opacity 280ms delay 83 / scale 330ms delay 233 / Y spring(0.9,0.8) delay 83 / 模糊 0→80 delay 167
        LaunchedEffect(leaving) {
            if (!leaving) return@LaunchedEffect
            val logoExitY = backdrop.logoYRef
            launch {
                kotlinx.coroutines.delay(83.milliseconds)
                animate(backdrop.logoOpacity, 0f, animationSpec = tween(280, easing = IonPortalEasing)) { value, _ ->
                    backdrop.logoOpacity = value
                }
            }
            launch {
                kotlinx.coroutines.delay(233.milliseconds)
                animate(backdrop.logoScale, 1.1f, animationSpec = tween(330, easing = IonPortalEasing)) { value, _ ->
                    backdrop.logoScale = value
                }
            }
            launch {
                kotlinx.coroutines.delay(83.milliseconds)
                // FolmeEase.spring(0.9, 0.8)：stiffness=(2π/0.8)²
                animate(logoExitY, logoExitTarget, animationSpec = spring(dampingRatio = 0.9f, stiffness = 61.6850f)) { value, _ ->
                    backdrop.logoYRef = value
                }
            }
            launch {
                kotlinx.coroutines.delay(167.milliseconds)
                animate(0f, 80f, animationSpec = tween(250, easing = IonPortalEasing)) { value, _ ->
                    backdrop.logoBlur = value
                }
            }
        }

        // ---- 时间线：一律「绘制阶段再读」----
        fun elapsedMsNow() = progress() * WELCOME_TRANSITION_MILLIS
        // 光场按整条过渡（1500ms）白化淡出，不走自身 3s 调色收束。
        fun bgOutNow() = (elapsedMsNow() / WELCOME_TRANSITION_MILLIS).coerceIn(0f, 1f)
        fun welcomeAlphaNow() = buttonEnter.value * (1f - easedRange(progress(), 0f, 0.08f))
        val backdropActive by remember { derivedStateOf { bgOutNow() < 1f } }
        val welcomeButtonShown by remember {
            derivedStateOf { buttonEnter.value > 0.001f && welcomeAlphaNow() > 0.01f }
        }

        // 按钮阴影的几何中心跟随欢迎页玻璃按钮（圆心距底 ButtonCenterFromBottom、直径 ButtonSize）。
        LaunchedEffect(screenW, screenH) {
            val px = with(density) { ButtonSize.toPx() }
            backdrop.buttonCenterX = with(density) { screenW.toPx() } / 2f
            backdrop.buttonCenterY = with(density) { (screenH - ButtonCenterFromBottom).toPx() }
            backdrop.buttonHalf = px / 2f
            backdrop.buttonRadius = px / 2f
        }

        // 光场 + 字标：录制进 glassBackdrop，供圆形按钮做实时柔光玻璃采样（按钮自己不进入采样层）。
        Box(
            modifier = Modifier.fillMaxSize().then(
                if (welcomeButtonShown && liveButton) {
                    Modifier.layerBackdrop(
                        glassBackdrop,
                        recordKey = backdropActive,
                        mustRecord = { bgOutNow() < 1f },
                    )
                } else Modifier,
            ),
        ) {
            // 静态渐变底：一直垫在最下面，光场淡完就是它
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(OobeBackgroundBrush),
            )
            HyperOSWelcomeBackdrop(
                state = backdrop,
                modifier = Modifier
                    .fillMaxSize()
                    // 光场白化 / 淡出 / 按钮阴影都挂在绘制阶段写，不靠重组。
                    .graphicsLayer {
                        val out = bgOutNow()
                        backdrop.settingProgress = out
                        backdrop.buttonShadowAlpha = welcomeAlphaNow()
                        backdrop.buttonCenterY = (screenH - ButtonCenterFromBottom).toPx()
                        alpha = 1f - out
                    },
                // 淡出到全透明后光场不可见，停逐帧重绘。
                active = backdropActive,
            )
        }

        // 上层：离场时滑入的下一页（由调用方驱动入场动画）
        content()

        // 圆形液态玻璃箭头按钮：点下去开始整段欢迎页过渡
        if (welcomeButtonShown) {
            IconButton(
                onClick = onStart,
                backdrop = if (liveButton) glassBackdrop else canvasButtonBackdrop,
                contentDescription = "开始",
                enabled = !leaving,
                buttonHeight = ButtonSize,
                containerColor = ButtonTint,
                fill = NoneFill,
                tone = BrightLargeTone,
                // 光场已自带随按钮移动的阴影和焦散。
                shadowAlpha = 0f,
                performHapticFeedback = false,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = ButtonCenterFromBottom - ButtonSize / 2)
                    .graphicsLayer {
                        alpha = welcomeAlphaNow()
                        scaleX = 0.8f + 0.2f * buttonEnter.value
                        scaleY = scaleX
                    },
            ) {
                Box(Modifier.size(ButtonSize).activationArrow { 1f })
            }
        }
    }
}

/** 线性区间映射后套 OobeQuartOut。 */
private fun easedRange(value: Float, start: Float, end: Float): Float {
    val t = ((value - start) / (end - start)).coerceIn(0f, 1f)
    return OobeQuartOutEasing.transform(t)
}

/** 以毫秒为单位的区间取 easing（语言页/设置页入场曲线共用）。 */
internal fun bezierSeg(
    elapsedMs: Float,
    startMs: Float,
    durationMs: Float,
    easing: Easing,
): Float {
    val t = ((elapsedMs - startMs) / durationMs).coerceIn(0f, 1f)
    return easing.transform(t)
}

/** SoftGlass 按钮与形变层使用同一条箭头路径，交接时保持尺寸不变。 */
private fun Modifier.activationArrow(alpha: () -> Float): Modifier = drawWithCache {
    val center = Offset(size.width / 2f, size.height / 2f)
    val arrowStroke = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
    // MorphingButton.drawArrow：38dp 箭杆，18dp / 45° 箭头。
    val half = 38.dp.toPx() / 2f
    val delta = 18.dp.toPx() * 0.70710677f
    val tip = center.x + half
    val arrow = Path().apply {
        moveTo(center.x - half, center.y)
        lineTo(tip, center.y)
        moveTo(tip, center.y)
        lineTo(tip - delta, center.y - delta)
        moveTo(tip, center.y)
        lineTo(tip - delta, center.y + delta)
    }
    onDrawBehind {
        val opacity = alpha()
        if (opacity > 0.01f) drawPath(arrow, Color(0xFF6B5A42), alpha = opacity, style = arrowStroke)
    }
}

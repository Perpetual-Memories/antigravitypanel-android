/**
 * 首次启动引导宿主（照 NexioSchedule 的 OOBE 移植）。
 *
 * 步骤：开始页 → 版权及免责声明 → 基础设置 → 账号登录 → 开始使用。
 * - 开始页（HyperOS 激活流）与下一页的交接：点击圆形玻璃按钮后光场白化、字标退场，
 *   下一页按语言页的入场曲线（自底部推上 780ms + 430ms 淡入）滑入；整条过渡 1500ms。
 * - 设置页之间：旧页缩到 0.98 + 模糊 8dp 淡出，新页反向淡入（与 Nexio 的设置页转场同参）。
 * - 收尾：点「开始使用」后整层缩到 0.8 + 模糊 8dp + 淡出 360ms，宿主的主界面同时从 1.36 倍弹到 1。
 */
package com.nzd.antigravitypanel.ui.onboarding

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.haooz.nexioui.motion.OobeHomeSpringEasing
import com.haooz.nexioui.motion.OobeSinOutEasing
import com.haooz.softglass.backdrop.GlassBackdrop
import com.haooz.softglass.backdrop.backdrops.layerBackdrop
import com.haooz.softglass.backdrop.backdrops.rememberCanvasBackdrop
import com.haooz.softglass.backdrop.backdrops.rememberLayerBackdrop
import com.haooz.softglass.platform.isRenderEffectSupported
import com.haooz.softglass.shape.ContinuousRoundedRectangle
import com.nzd.antigravitypanel.data.settings.UserSettings
import com.nzd.antigravitypanel.ui.component.BackHandlerCompat
import com.nzd.antigravitypanel.ui.component.rememberScreenCornerRadius
import kotlinx.coroutines.launch

/** 退场时长（毫秒）：结束后才回调宿主撤下引导（同 Nexio 的 OOBE_FINISH_MILLIS）。 */
internal const val ONBOARDING_FINISH_MILLIS = 360

/** 退场时的最大模糊（dp）与缩小比例（同 Nexio）。 */
private const val OOBE_FINISH_BLUR_DP = 8f
private const val OOBE_FINISH_SHRINK = 0.2f

/** 语言页（本应用是声明页）入场：整页自底部推上 780ms + 淡入 430ms（同 Nexio）。 */
private const val PAGE_SLIDE_ENTER_MILLIS = 780f
private const val PAGE_FADE_MILLIS = 430f
private val ListSlideEasing = CubicBezierEasing(0.17f, 0.89f, 0.32f, 1f)
private val EnterAlphaEasing = CubicBezierEasing(0f, 0f, 0.58f, 1f)

/**
 * 引导层入口。
 *
 * @param settings 直接读写真实偏好（基础设置页的开关立即落盘）
 * @param loggedIn 当前是否已持有登录凭证（登录页顶部显示「已登录」）
 * @param accountName 已登录账号的昵称，没有就为 null
 * @param mainContentLoaded 宿主的主界面首帧已就绪，完成页的「开始使用」等它
 * @param onConsentAgreed 在声明页点「继续」：宿主立即把同意版本落盘
 * @param onReachedFinishPage 走到完成页：宿主据此开始预加载主界面
 * @param onFinishStart 开始退场：宿主据此把主界面弹到 1
 * @param onFinish 退场动画播完，引导可以撤下
 */
@Composable
fun OnboardingFlow(
    settings: UserSettings,
    loggedIn: Boolean,
    accountName: String?,
    mainContentLoaded: Boolean,
    onConsentAgreed: () -> Unit,
    onReachedFinishPage: () -> Unit,
    onFinishStart: () -> Unit,
    onFinish: () -> Unit,
    onOpenScanner: () -> Unit,
    onOpenYybLogin: () -> Unit,
    onPickHar: () -> Unit,
    onOpenManualCookie: () -> Unit,
) {
    OnboardingNexioTheme {
        OnboardingFlowContent(
            settings = settings,
            loggedIn = loggedIn,
            accountName = accountName,
            mainContentLoaded = mainContentLoaded,
            onConsentAgreed = onConsentAgreed,
            onReachedFinishPage = onReachedFinishPage,
            onFinishStart = onFinishStart,
            onFinish = onFinish,
            onOpenScanner = onOpenScanner,
            onOpenYybLogin = onOpenYybLogin,
            onPickHar = onPickHar,
            onOpenManualCookie = onOpenManualCookie,
        )
    }
}

@Composable
private fun OnboardingFlowContent(
    settings: UserSettings,
    loggedIn: Boolean,
    accountName: String?,
    mainContentLoaded: Boolean,
    onConsentAgreed: () -> Unit,
    onReachedFinishPage: () -> Unit,
    onFinishStart: () -> Unit,
    onFinish: () -> Unit,
    onOpenScanner: () -> Unit,
    onOpenYybLogin: () -> Unit,
    onPickHar: () -> Unit,
    onOpenManualCookie: () -> Unit,
) {
    // 当前设置页索引（null = 还在欢迎页阶段；0..3 = SetupSteps）
    var step by remember { mutableStateOf<Int?>(null) }
    // 当前展示的设置页 & 切页过渡（旧页/新页交叉缩放模糊）
    var shownStep by remember { mutableIntStateOf(-1) }
    var fromStep by remember { mutableIntStateOf(-1) }
    var everSwitched by remember { mutableStateOf(false) }
    var agreed by remember { mutableStateOf(false) }
    var finishing by remember { mutableStateOf(false) }

    // 欢迎页离场：progress 0→1 走完整条 1500ms 时间线
    val welcomeProgress = remember { Animatable(0f) }
    var welcomeLeaving by remember { mutableStateOf(false) }
    var welcomeVisible by remember { mutableStateOf(true) }

    val scope = rememberCoroutineScope()

    val colorMode by settings.colorMode.collectAsState()
    val blurEnabled by settings.blurEnabled.collectAsState()
    val predictiveBackEnabled by settings.predictiveBackEnabled.collectAsState()

    // 首次进入 Setup（欢迎页滑入）时 stepProgress 直接是 1，不再叠一层设置页转场；
    // 之后设置页之间切换才是 0→1 的 270ms 转场（同 Nexio OnboardingSetupScreen）。
    val stepProgress = remember(shownStep) { Animatable(if (everSwitched) 0f else 1f) }
    val currentIndex = shownStep.coerceIn(0, SetupSteps.lastIndex)
    val currentStep = SetupSteps[currentIndex]
    val finishIncoming = currentStep.kind == OobeKind.Finish

    LaunchedEffect(stepProgress) {
        stepProgress.animateTo(
            1f,
            tween(OobePageTransitionSpec.DURATION_MS, easing = FastOutSlowInEasing),
        )
        fromStep = -1
        if (finishIncoming) {
            // 先让完成页落定、撤掉旧页，再把下一帧交给主页预加载。
            withFrameNanos { }
            onReachedFinishPage()
        }
    }

    fun startWelcome() {
        if (welcomeLeaving || finishing) return
        welcomeLeaving = true
        // 目标页（声明页）立刻开始滑入；stepProgress 初始为 1，不额外播设置页转场
        step = 0
        shownStep = 0
        fromStep = -1
        scope.launch {
            welcomeProgress.animateTo(
                1f,
                tween(WELCOME_TRANSITION_MILLIS, easing = LinearEasing),
            )
            welcomeVisible = false
            // 过渡结束就撤掉「离场中」标记，否则返回键与返回欢迎页的守卫会一直拦着
            welcomeLeaving = false
        }
    }

    /** 从声明页返回欢迎页：复位到欢迎页初始态（光场入场重播）。 */
    fun backToWelcome() {
        if (finishing || welcomeLeaving) return
        scope.launch {
            welcomeProgress.snapTo(0f)
            everSwitched = false
            welcomeLeaving = false
            step = null
            shownStep = -1
            fromStep = -1
            welcomeVisible = true
        }
    }

    fun goToStep(target: Int) {
        if (finishing) return
        val clamped = target.coerceIn(0, SetupSteps.lastIndex)
        if (shownStep == clamped) return
        if (shownStep < 0) {
            step = clamped
            shownStep = clamped
            fromStep = -1
            return
        }
        everSwitched = true
        fromStep = shownStep
        step = clamped
        shownStep = clamped
    }

    fun goBack() {
        if (finishing) return
        // 欢迎页光场 → 声明页的 1500ms 过渡中不接受返回
        if (welcomeLeaving) return
        val cur = step ?: return
        if (cur == 0) {
            // 声明页返回：复位回欢迎页（光场入场会重播）
            backToWelcome()
        } else {
            goToStep(cur - 1)
        }
    }

    // 系统返回：欢迎页是根页，返回交还系统（退出应用）；声明页可退回欢迎页；
    // 中间设置页逐步回退；完成页不拦截（同 Nexio：返回直接交还系统）；退场期间吞掉返回。
    BackHandlerCompat(enabled = finishing || welcomeLeaving || (step != null && currentStep.kind != OobeKind.Finish)) {
        if (!finishing && !welcomeLeaving) goBack()
    }

    // ---- 退场：整层缩到 0.8 + 模糊 8dp + 淡出（同 Nexio OnboardingFlow）----
    val blurSupported = remember { isRenderEffectSupported() }
    val density = LocalDensity.current
    val finishBlurPx = remember(density) { with(density) { OOBE_FINISH_BLUR_DP.dp.toPx() } }
    val screenCornerRadius = rememberScreenCornerRadius()
    val finishClipShape = remember(screenCornerRadius) {
        if (screenCornerRadius > 0.dp) ContinuousRoundedRectangle(screenCornerRadius) else null
    }
    val finishScale by animateFloatAsState(
        targetValue = if (finishing) 1f else 0f,
        animationSpec = tween(ONBOARDING_FINISH_MILLIS, easing = OobeHomeSpringEasing),
        label = "onboardingFinishScale",
    )
    val finishAlpha by animateFloatAsState(
        targetValue = if (finishing) 1f else 0f,
        animationSpec = tween(ONBOARDING_FINISH_MILLIS, easing = OobeSinOutEasing),
        label = "onboardingFinishAlpha",
        finishedListener = { if (it == 1f) onFinish() },
    )

    // 不缩放的浅色底直接按透明度绘制，四角不露深色 surface。
    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind { drawRect(brush = OobeBackgroundBrush, alpha = 1f - finishAlpha) }
            // 命中范围不跟着退场缩小，避免连点穿透到主页。
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    if (finishing) down.consume()
                }
            },
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = 1f - finishAlpha
                    val radius = finishBlurPx * finishScale
                    renderEffect = if (blurSupported && radius > 0.01f) {
                        BlurEffect(null, radius, radius, TileMode.Clamp)
                    } else {
                        null
                    }
                }
                .graphicsLayer {
                    val shrink = 1f - OOBE_FINISH_SHRINK * finishScale
                    scaleX = shrink
                    scaleY = shrink
                    if (finishing && finishClipShape != null) {
                        shape = finishClipShape
                        clip = true
                    }
                },
        ) {
            // 欢迎页光场层（含圆形玻璃按钮）。离场后撤下，由设置页自己的渐变底接管。
            if (welcomeVisible) {
                OnboardingWelcomeStage(
                    progress = { welcomeProgress.value },
                    leaving = welcomeLeaving,
                    onStart = ::startWelcome,
                )
            }

            // 设置页内容：从点按钮那一刻起就在同一槽位组合（保证 Lottie 不因分层切换重播）。
            // 欢迎页仍在时按 Nexio 语言页入场曲线滑入、淡入，并让光场在它下方白化淡出。
            if (step != null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            if (welcomeVisible) {
                                val ms = welcomeProgress.value * WELCOME_TRANSITION_MILLIS
                                translationY =
                                    (1f - bezierSeg(ms, 0f, PAGE_SLIDE_ENTER_MILLIS, ListSlideEasing)) * size.height
                                alpha = bezierSeg(ms, 40f, 200f, EnterAlphaEasing) *
                                    IonPortalEasing.transform((ms / PAGE_FADE_MILLIS).coerceIn(0f, 1f))
                            } else {
                                translationY = 0f
                                alpha = 1f
                            }
                        },
                ) {
                    SetupPagesHost(
                        shownIndex = shownStep,
                        fromIndex = fromStep,
                        progress = { stepProgress.value },
                        finishing = finishing,
                        drawBackground = !welcomeVisible,
                        // 欢迎页滑入过渡（1500ms）期间不响应底部按钮，避免转场中途被点走
                        interactive = !welcomeVisible,
                        agreed = agreed,
                        onAgreedChange = { agreed = it },
                        colorMode = colorMode,
                        blurEnabled = blurEnabled,
                        predictiveBackEnabled = predictiveBackEnabled,
                        onColorModeChange = { scope.launch { settings.setColorMode(it) } },
                        onBlurChange = { scope.launch { settings.setBlurEnabled(it) } },
                        onPredictiveBackChange = { scope.launch { settings.setPredictiveBackEnabled(it) } },
                        loggedIn = loggedIn,
                        accountName = accountName,
                        onOpenScanner = onOpenScanner,
                        onOpenYybLogin = onOpenYybLogin,
                        onPickHar = onPickHar,
                        onOpenManualCookie = onOpenManualCookie,
                        mainContentLoaded = mainContentLoaded,
                        onFinishRequest = {
                            if (mainContentLoaded && !finishing) {
                                finishing = true
                                onFinishStart()
                            }
                        },
                        onBack = ::goBack,
                        onNext = {
                            val cur = step
                            if (cur != null) {
                                if (cur == 0) {
                                    // 协议页点继续即视为同意：立刻把版本落盘，中途退出也不会再弹引导。
                                    onConsentAgreed()
                                }
                                goToStep(cur + 1)
                            }
                        },
                    )
                }
            }
        }
    }
}

/**
 * 设置页容器：背景层（渐变 / 完成页光场）+ 页面内容 + 顶栏返回键 + 底部主按钮。
 *
 * @param drawBackground 欢迎页离场期间为 false（背景是欢迎页光场，由它垫在下面）；
 *   欢迎页撤下后为 true（自己的渐变底 + 完成页流光）
 * @param progress 当前设置页转场进度 0..1（稳定态为 1）
 */
@Composable
private fun SetupPagesHost(
    shownIndex: Int,
    fromIndex: Int,
    progress: () -> Float,
    finishing: Boolean,
    drawBackground: Boolean,
    interactive: Boolean,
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
    mainContentLoaded: Boolean,
    onFinishRequest: () -> Unit,
    onBack: () -> Unit,
    onNext: () -> Unit,
) {
    val steps = SetupSteps
    val lastStep = steps.lastIndex
    val currentIndex = shownIndex.coerceIn(0, lastStep)
    val current = steps[currentIndex]
    val finishIncoming = current.kind == OobeKind.Finish
    val blurSupported = remember { isRenderEffectSupported() }

    // 页面级玻璃采样源：背景 + 页面内容录进这一层，按钮采样它（按钮本身留在录制层之外）。
    val backdrop = rememberLayerBackdrop()
    // 欢迎页离场期间背景是欢迎页光场（不在本录制层里）：按钮改用渐变底兜底采样，
    // 避免玻璃采到透明层；欢迎页撤下后切回真实录制层。
    val fallbackBackdrop = rememberCanvasBackdrop { drawRect(OobeBackgroundBrush) }
    val interactiveBackdrop: GlassBackdrop = if (drawBackground) backdrop else fallbackBackdrop
    val recordKey = remember(
        currentIndex,
        fromIndex,
        finishIncoming,
        agreed,
        loggedIn,
        accountName,
        colorMode,
        blurEnabled,
        predictiveBackEnabled,
    ) {
        listOf(
            currentIndex,
            fromIndex,
            finishIncoming,
            agreed,
            loggedIn,
            accountName,
            colorMode,
            blurEnabled,
            predictiveBackEnabled,
        )
    }
    // 切页动画在绘制期推进：按上一帧的进度判断变化即可在落定帧补录；完成页的流光常驻逐帧。
    val mustRecord: () -> Boolean = remember(currentIndex, finishIncoming, progress) {
        var lastProgress = Float.NaN
        {
            val p = progress()
            val moved = p != lastProgress
            lastProgress = p
            finishIncoming || moved
        }
    }

    // 完成页的按钮要等主界面加载完；其它页的按钮跟内容一起淡入
    val buttonVisible = current.kind != OobeKind.Finish || mainContentLoaded
    val buttonAlpha by animateFloatAsState(
        targetValue = if (buttonVisible) 1f else 0f,
        animationSpec = tween(320),
        label = "oobePrimaryButtonAlpha",
    )
    // 落定后才可点（布尔翻转才重组，不随每帧 progress 走）
    val settled by remember { derivedStateOf { progress() >= 1f } }
    // 新页过 1/3 行程再开播 Lottie，避免还没露脸就播完
    val lottieReady by remember { derivedStateOf { progress() >= 0.35f } }

    Box(modifier = Modifier.fillMaxSize()) {
        // 录制层：下层背景 + 页面内容（含协议页同意行）
        Box(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(backdrop, recordKey = recordKey, mustRecord = if (finishing) null else mustRecord),
        ) {
            if (drawBackground) {
                // 实色垫底：底部玻璃按钮采样的是这一层，整层透明会让它采到空气。
                Box(Modifier.fillMaxSize().background(OobeBackgroundBase))

                // 普通步骤的底色；完成页把它让给流光，随切页进度淡出而不是硬切
                Box(
                    Modifier.fillMaxSize().drawBehind {
                        val a = if (finishIncoming) 1f - progress() else 1f
                        if (a > 0.001f) drawRect(OobeBackgroundBrush, alpha = a)
                    },
                )

                // 完成页用欢迎页那套 HyperOS 光场（同一渲染链），随切页进度淡入；
                // 流光与字标都须留在这一层，玻璃按钮才采得到。
                if (finishIncoming) {
                    val finishGlowState = remember {
                        HyperOSBackdropState().apply {
                            // 完成页不要重播入场，直接停在欢迎页流光的稳定态。
                            lightProgress = 1f
                            rippleProgress = 1f
                            rippleOpacity = 1f
                            waveProgress = 1.2f
                            waveOpacity = 0.8f
                            waveCenterY = 0.5f
                            // 字标交给光场：与欢迎页同一套纹理/流光，停在入场完成态
                            logoOpacity = 1f
                            logoScale = 1f
                            logoYRef = 0f
                            buttonShadowAlpha = 0f
                            settingProgress = 0f
                        }
                    }
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = progress() },
                    ) {
                        HyperOSWelcomeBackdrop(
                            state = finishGlowState,
                            modifier = Modifier.fillMaxSize(),
                            frozen = finishing,
                        )
                    }
                    OobeFinishHero(desc = current.desc, progress = progress)
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.safeDrawing),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    val from = fromIndex
                    if (from in steps.indices) {
                        OobeStepPage(
                            step = steps[from],
                            old = true,
                            progress = progress,
                            blurSupported = blurSupported,
                            playLottie = true,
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
                    OobeStepPage(
                        step = current,
                        old = false,
                        progress = progress,
                        blurSupported = blurSupported,
                        playLottie = lottieReady,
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

                    // 同意行叠在本页最下方（贴近底部继续按钮）：属于页面内部，但不占滚动布局
                    if (current.kind == OobeKind.Terms) {
                        TermsAgreeRow(
                            agreed = agreed,
                            onAgreedChange = onAgreedChange,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .zIndex(2f)
                                .graphicsLayer { alpha = progress() }
                                .padding(bottom = 16.dp),
                        )
                    }
                }

                // 给悬浮在底部的按钮留出高度，避免遮住内容
                Spacer(Modifier.height(50.dp + 38.dp))
            }
        }

        // 返回键与「继续」共用 backdrop，且都置于录制层外，避免按钮入采样源形成循环采样。
        Box(
            Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top)),
        ) {
            OobeActionBar(
                showBack = current.kind != OobeKind.Finish,
                backdrop = interactiveBackdrop,
                onBack = onBack,
            )
        }

        OobePrimaryButton(
            text = if (current.kind == OobeKind.Finish) "开始使用" else "继续",
            backdrop = interactiveBackdrop,
            // 按钮在转场途中就露出来了，但要等落定才可点
            enabled = interactive && settled && buttonVisible && (current.kind != OobeKind.Terms || agreed),
            primary = true,
            fillColor = if (current.kind == OobeKind.Finish) Color.White else null,
            textColor = if (current.kind == OobeKind.Finish) Color(0xFF000000) else null,
            onClick = {
                if (current.kind == OobeKind.Finish) {
                    onFinishRequest()
                } else {
                    onNext()
                }
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                // 完成页等主界面加载完再轻微上浮淡入；其它页 alpha 早已是 1
                .graphicsLayer {
                    alpha = buttonAlpha
                    translationY = (1f - buttonAlpha) * 10.dp.toPx()
                },
        )
    }
}

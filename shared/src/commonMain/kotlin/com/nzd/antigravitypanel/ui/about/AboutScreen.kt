package com.nzd.antigravitypanel.ui.about

import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.nzd.antigravitypanel.data.update.DOWNLOAD_EXTRACT_CODE
import com.nzd.antigravitypanel.data.update.DOWNLOAD_PAGE_URL
import com.nzd.antigravitypanel.data.update.UpdateRepository
import com.nzd.antigravitypanel.ui.component.BarBackdropContent
import com.nzd.antigravitypanel.ui.component.BarBlurHost
import com.nzd.antigravitypanel.ui.component.DEFAULT_PREDICTIVE_BACK_TRANSLATION_PERCENT
import com.nzd.antigravitypanel.ui.component.LocalBarBlurBackdrop
import com.nzd.antigravitypanel.ui.component.PredictiveNavBackHandler
import com.nzd.antigravitypanel.ui.component.PredictiveNavBackdrop
import com.nzd.antigravitypanel.ui.component.PredictiveNavLayer
import com.nzd.antigravitypanel.ui.component.appMarkPainter
import com.nzd.antigravitypanel.ui.component.appVersionName
import com.nzd.antigravitypanel.ui.component.copyToClipboard
import com.nzd.antigravitypanel.ui.component.developerAvatarPainter
import com.nzd.antigravitypanel.ui.component.effect.BgEffectBackground
import com.nzd.antigravitypanel.ui.component.MaterialGlyphs
import com.nzd.antigravitypanel.ui.component.openUrl
import com.nzd.antigravitypanel.ui.component.rememberPredictiveNavLayerState
import com.nzd.antigravitypanel.ui.component.showToast
import com.nzd.antigravitypanel.ui.settings.SettingsItemMargin
import com.nzd.antigravitypanel.ui.theme.isInDarkTheme
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurBlendMode
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.icon.symbol.Community
import top.yukonga.miuix.kmp.icon.symbol.Contacts
import top.yukonga.miuix.kmp.icon.symbol.Copy
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Link
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import com.nzd.antigravitypanel.ui.component.imageVector
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import com.nzd.antigravitypanel.ui.component.GlassBackButton
import com.nzd.antigravitypanel.ui.component.LocalPageBackdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import com.nzd.antigravitypanel.ui.component.overScrollTopAppBar

/** 项目仓库。关于页的「GitHub」条目点开的就是它，summary 里去掉了协议头。 */
private const val PROJECT_URL = "https://github.com/Perpetual-Memories/antigravitypanel-android"

/**
 * 一位开发者。
 *
 * @param avatarUrl 头像地址。**null = 用包里那张本地图**（[developerAvatarPainter]），
 *   非 null 走 `AsyncImage` 去拉。第一位是本地图是因为那张图本来就在包里，
 *   再走一趟网络只是给自己多一个"可能失败"的环节。
 */
private data class Developer(
    val name: String,
    val handle: String,
    val url: String,
    val avatarUrl: String? = null,
)

/**
 * 开发者列表。顺序即卡片上的顺序。
 *
 * ⚠️ GitHub 头像用 `https://github.com/<用户名>.png` 这个固定入口：
 * 它会 302 到 `avatars.githubusercontent.com`，**不用自己拼那个 CDN 域名** ——
 * 官方换的是重定向目标，这个入口一直是好的。
 * 而且必须是 `https`：app 没开明文流量，`http://` 会被系统直接拦掉，Coil 静默失败。
 */
private val DEVELOPERS = listOf(
    Developer(
        name = "永恒的回忆",
        handle = "@Perpetual Memories",
        url = "https://github.com/Perpetual-Memories",
    ),
    Developer(
        name = "哈曼曼曼曼曼",
        handle = "@HaMan412",
        url = "https://github.com/HaMan412",
        avatarUrl = "https://github.com/HaMan412.png",
    ),
)
private const val QQ_GROUP = "1004721478"

/** 版权及免责声明正文。关于页的弹窗和首次启动引导的声明页共用同一份，改一处即可。 */
internal val DISCLAIMER_LINES = listOf(
    "本应用使用的游戏素材（名称、图标、地图与武器数据等）版权均归《逆战：未来》运营方所有。",
    "本应用完全免费、非商业用途，不收取任何费用，也不含任何形式的广告与推广。",
    "本应用仅读取官方已开放的战绩接口数据，不涉及图像识别、内存注入或任何游戏数据修改。",
)

/**
 * 关于。
 *
 * 页面**上半部分（logo + 应用名 + 版本 + 动态渐变背景 + 渐隐）是 miuix 官方示例
 * `example/.../AboutPage.kt` 的搬运**，不是我自己拼的：
 * - 背景走 `BgEffectBackground`（AGSL 着色器画的四色斑流动渐变），
 * - 渐隐的进度 `scrollProgress` 由列表里那块 `logoSpacer` 的高度反推，
 * - 三个元素各自有错开的进度曲线（版本最先开始淡、图标最后），
 * - 顶栏只在完全滚过去之后才模糊、标题才显形。
 *
 * 下半部分（开发者 / 讨论 / 项目）是我们自己的内容，沿用 HyperIsland 的分组卡片。
 */
@Composable
fun AboutScreen(
    onBack: () -> Unit,
    liquidGlassEnabled: Boolean = true,
    predictiveBackTranslation: Int = DEFAULT_PREDICTIVE_BACK_TRANSLATION_PERCENT.toInt(),
    predictiveBackEnabled: Boolean = true,
) {
    var showDisclaimer by remember { mutableStateOf(false) }
    var showReferences by remember { mutableStateOf(false) }
    val referenceNavState = rememberPredictiveNavLayerState()
    val version = remember { appVersionName() }
    val topAppBarScrollBehavior = MiuixScrollBehavior()
    val lazyListState = rememberLazyListState()

    // ---- 检查更新 ----
    val scope = rememberCoroutineScope()
    // 单独一条 HttpClient：它打的是 GitHub，和游戏接口不是一回事。
    // 共用 NzApi 那条连接只会互相拖超时，还会把 cookie 带到一个根本不需要它的域名上
    val updateRepository = remember { UpdateRepository() }
    DisposableEffect(Unit) {
        onDispose { updateRepository.close() }
    }
    var checkingUpdate by remember { mutableStateOf(false) }
    var updateState by remember { mutableStateOf<UpdateCheckState?>(null) }

    fun checkUpdate() {
        // 连点两下不该发两次请求：请求本身没有副作用，但结果回来两次会连着弹两个窗
        if (checkingUpdate) return
        scope.launch {
            checkingUpdate = true
            // 异常在这里接住：null（没新版）和抛异常（没查成）要给两种不同的反馈
            val result = runCatching { updateRepository.fetchIfNewer(version) }
            checkingUpdate = false
            result
                .onSuccess { update ->
                    if (update == null) {
                        showToast("已经是最新版本")
                    } else {
                        updateState = UpdateCheckState.Available(version, update)
                    }
                }
                .onFailure { updateState = UpdateCheckState.Failed }
        }
    }

    /**
     * 去下载页。顺序是**先复制、再提示、最后切浏览器**：
     * 切成浏览器之后 Toast 就看不见了，而用户此刻正需要知道提取码已经在剪贴板里。
     */
    fun goDownload() {
        copyToClipboard(DOWNLOAD_EXTRACT_CODE, "提取码")
        showToast("提取码 $DOWNLOAD_EXTRACT_CODE 已复制，到下载页粘贴即可")
        openUrl(DOWNLOAD_PAGE_URL)
    }

    // 进度不是"滚了多少 dp"，而是"logoSpacer 被滚掉了多少比例"。
    // 用 spacer 的实际高度做分母，logo 内容多高都不会让曲线跑偏。
    val scrollProgress by remember {
        derivedStateOf {
            when {
                lazyListState.firstVisibleItemIndex > 0 -> 1f

                else -> {
                    val spacer = lazyListState.layoutInfo.visibleItemsInfo
                        .firstOrNull { it.key == "logoSpacer" }
                    if (spacer != null && spacer.size > 0) {
                        (lazyListState.firstVisibleItemScrollOffset.toFloat() / spacer.size)
                            .coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                }
            }
        }
    }

    BarBlurHost(enabled = liquidGlassEnabled) {
        val backdrop = LocalPageBackdrop.current
        Scaffold(
            topBar = {
                // 没滚到顶之前什么都不铺：顶栏浮在动态渐变上，标题随 scrollProgress 淡入；
                // 滚到顶（logo 完全滚走）才显示底带 —— 与 KernelSU AboutMiuix 同款。
                GlassTopAppBar(
                    title = "关于",
                    backdrop = backdrop,
                    progressiveBlur = true,
                    expandable = false,
                    scrollBehavior = topAppBarScrollBehavior,
                    isContentScrolled = lazyListState.canScrollBackward,
                    titleAlpha = { ((scrollProgress - 0.35f) / 0.65f).coerceIn(0f, 1f) },
                    backgroundAlpha = { if (scrollProgress == 1f) 1f else 0f },
                    navigationIcon = { GlassBackButton(onBack = onBack) },
                )
            },
        ) { innerPadding ->
            BarBackdropContent(modifier = Modifier.fillMaxSize()) {
                AboutContent(
                    topBarPadding = innerPadding.calculateTopPadding(),
                    bottomPadding = innerPadding.calculateBottomPadding(),
                    scrollBehavior = topAppBarScrollBehavior,
                    lazyListState = lazyListState,
                    scrollProgress = { scrollProgress },
                    version = version,
                    updateChecking = checkingUpdate,
                    onCheckUpdate = ::checkUpdate,
                    onOpenReferences = { showReferences = true },
                    onShowDisclaimer = { showDisclaimer = true },
                )
            }
        }

        // ---- 三级页：引用 ----
        // 挂在关于页自己的 BarBlurHost 里（一级页那层 backdrop 就在手边），
        // 且必须放在 Scaffold **之后**，否则盖不住顶栏。
        // 返回只关这一层，关于页还在——HyperIsland 里引用是平级的二级页，
        // 我们多套一层是因为关于本身已经是二级页了。
        PredictiveNavBackdrop(state = referenceNavState, modifier = Modifier.fillMaxSize())
        PredictiveNavLayer(
            visible = showReferences,
            state = referenceNavState,
            maxTranslationPercent = predictiveBackTranslation.toLong(),
        ) {
            ReferencesScreen(
                onBack = { showReferences = false },
                liquidGlassEnabled = liquidGlassEnabled,
            )
        }
        PredictiveNavBackHandler(
            visible = showReferences,
            enabled = showReferences,
            state = referenceNavState,
            maxTranslationPercent = predictiveBackTranslation.toLong(),
            predictive = predictiveBackEnabled,
            onDismiss = { showReferences = false },
        )
    }

    UpdateCheckDialogs(
        state = updateState,
        onDismiss = { updateState = null },
        onDownload = { goDownload() },
    )

    if (showDisclaimer) {
        GlassDialog(
            backdrop = LocalPageBackdrop.current,
            show = true,
            title = "版权及免责声明",
            onDismissRequest = { showDisclaimer = false },
        ) {
            Column {
                DISCLAIMER_LINES.forEach { line ->
                    Text(
                        text = line,
                        modifier = Modifier.padding(bottom = 10.dp),
                        fontSize = 14.sp,
                        color = MiuixTheme.colorScheme.onSurface,
                    )
                }
                GlassDialogButton(
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .fillMaxWidth(),
                    onClick = { showDisclaimer = false },
                ) {
                    Text("好的")
                }
            }
        }
    }
}

/**
 * 页面的实际内容：一块动态渐变背景打底，logo 那列**浮在**列表之上，
 * 列表用第一项 `logoSpacer` 把位置让出来。
 */
@Composable
private fun AboutContent(
    topBarPadding: Dp,
    bottomPadding: Dp,
    scrollBehavior: ScrollBehavior,
    lazyListState: LazyListState,
    scrollProgress: () -> Float,
    version: String,
    updateChecking: Boolean,
    onCheckUpdate: () -> Unit,
    onOpenReferences: () -> Unit,
    onShowDisclaimer: () -> Unit,
) {
    val surfaceColor = MiuixTheme.colorScheme.surface
    // 这一层 backdrop 是给 logo 文字采样用的：它采的就是身后那块渐变
    val backdrop = if (isRuntimeShaderSupported()) {
        rememberLayerBackdrop(backgroundColor = surfaceColor)
    } else {
        null
    }

    val scrollPadding = PaddingValues(top = topBarPadding, bottom = bottomPadding)
    val logoTopPadding = topBarPadding + 40.dp

    val isInDark = isInDarkTheme()
    val logoBlend = remember(isInDark) {
        if (isInDark) {
            listOf(
                BlendColorEntry(Color(0xE6A1A1A1), BlurBlendMode.ColorDodge),
                BlendColorEntry(Color(0x4DE6E6E6), BlurBlendMode.LinearLight),
                BlendColorEntry(Color(0xFF1AF500), BlurBlendMode.Lab),
            )
        } else {
            listOf(
                BlendColorEntry(Color(0xCC4A4A4A), BlurBlendMode.ColorBurn),
                BlendColorEntry(Color(0xFF4F4F4F), BlurBlendMode.LinearLight),
                BlendColorEntry(Color(0xFF1AF200), BlurBlendMode.Lab),
            )
        }
    }
    val noiseCoefficient = BlurDefaults.NoiseCoefficient
    val density = LocalDensity.current
    var logoHeightDp by remember { mutableStateOf(300.dp) }

    BgEffectBackground(
        dynamicBackground = true,
        isFullSize = true,
        modifier = Modifier.fillMaxSize(),
        bgModifier = if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier,
        alpha = { 1f - scrollProgress() },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    top = logoTopPadding + 52.dp,
                    start = 12.dp,
                    end = 12.dp,
                )
                .onSizeChanged { size ->
                    with(density) { logoHeightDp = size.height.toDp() }
                },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // 图标：照 HyperIsland 关于页的做法 —— **不垫白底板**，直接拿 logo 字形
            // 当遮罩，用下面标题那同一套 logo blend 刷色（颜色来自身后那块动态渐变）。
            // 外框 108dp（原 88dp，放大一档让顶部 logo 更醒目）；滚动时的淡出 / 缩放曲线没动。
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(108.dp)
                    .graphicsLayer {
                        val iconProgress = ((scrollProgress() - 0.35f) / 0.15f).coerceIn(0f, 1f)
                        alpha = 1 - iconProgress
                        scaleX = 1 - (iconProgress * 0.05f)
                        scaleY = 1 - (iconProgress * 0.05f)
                    },
            ) {
                BlendedAppMark(
                    backdrop = backdrop,
                    blendColors = logoBlend,
                    modifier = Modifier.fillMaxSize(),
                )
            }
            Text(
                modifier = Modifier
                    .padding(top = 12.dp, bottom = 5.dp)
                    .graphicsLayer {
                        val projectNameProgress = ((scrollProgress() - 0.20f) / 0.15f).coerceIn(0f, 1f)
                        alpha = 1 - projectNameProgress
                        scaleX = 1 - (projectNameProgress * 0.05f)
                        scaleY = 1 - (projectNameProgress * 0.05f)
                    }
                    .then(
                        if (backdrop != null) {
                            Modifier.textureBlur(
                                backdrop = backdrop,
                                shape = RoundedCornerShape(16.dp),
                                blurRadius = 150f,
                                noiseCoefficient = noiseCoefficient,
                                colors = BlurDefaults.blurColors(blendColors = logoBlend),
                                contentBlendMode = BlendMode.DstIn,
                            )
                        } else {
                            Modifier
                        },
                    )
                    // 遮罩是按**这一层的边界**裁的，圆角就长在首尾两个字的角上。
                    // 把文字往里收一圈（比圆角半径大），字就完整了。
                    // 这一层 padding 必须在 textureBlur **之后**：放在前面等于把遮罩也缩了，
                    // 圆角照样压在字上。
                    .padding(horizontal = 20.dp),
                text = "反重力数据面板",
                color = MiuixTheme.colorScheme.onBackground,
                fontWeight = FontWeight.Bold,
                fontSize = 35.sp,
            )
            Text(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        val versionCodeProgress = ((scrollProgress() - 0.05f) / 0.15f).coerceIn(0f, 1f)
                        alpha = 1 - versionCodeProgress
                        scaleX = 1 - (versionCodeProgress * 0.05f)
                        scaleY = 1 - (versionCodeProgress * 0.05f)
                    },
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                text = "v$version",
                fontSize = 14.sp,
                textAlign = TextAlign.Center,
            )
        }

        LazyColumn(
            state = lazyListState,
            modifier = Modifier
                .fillMaxSize()
                .overScrollTopAppBar(scrollBehavior)
                // 甩到列表顶 / 底时的一记轻振动（NexioSchedule 同款）
                .scrollEndHaptic()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = PaddingValues(
                top = scrollPadding.calculateTopPadding(),
                start = 0.dp,
                end = 0.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 给上面那块浮着的 logo 让位。它的高度就是渐隐进度的分母
            item(key = "logoSpacer") {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(
                            logoHeightDp + 52.dp + logoTopPadding -
                                scrollPadding.calculateTopPadding() + 126.dp,
                        ),
                )
            }

            item(key = "developer") {
                AboutSectionTitle("开发者")
                Card(modifier = Modifier.padding(horizontal = 12.dp).fillMaxWidth()) {
                    DeveloperCard()
                }
            }
            item(key = "discussion") {
                AboutSectionTitle("讨论")
                Card(modifier = Modifier.padding(horizontal = 12.dp).fillMaxWidth()) {
                    AboutAction(
                        title = "PC 端《反重力数据面板》交流群",
                        icon = MiuixIcons.Symbol.Community.imageVector,
                        summary = QQ_GROUP,
                        endIcon = MiuixIcons.Symbol.Copy.imageVector,
                        endIconSize = 26.dp,
                    ) {
                        copyToClipboard(QQ_GROUP, "QQ 群号")
                    }
                }
            }
            item(key = "project") {
                AboutSectionTitle("项目")
                Card(modifier = Modifier.padding(horizontal = 12.dp).fillMaxWidth()) {
                    // 检查更新放这一组的第一条：它是这一页里唯一一个"点下去会干活"的条目，
                    // 压在版权声明后面就没人找得到了
                    AboutAction(
                        title = "检查更新",
                        icon = MiuixIcons.Symbol.Refresh.imageVector,
                        // 这条摘要改成"说明这条路怎么走"而不是"当前版本号"：
                        // 版本号在上面标题那一栏已经说了，而 api.github.com 在国内时好时坏，
                        // 不提前说清"查不到多半是网络"，用户只会以为 app 坏了
                        summary = if (updateChecking) {
                            "正在检查…"
                        } else {
                            "使用 GitHub Releases API 检查更新，若无法正常获取请尝试准备合适工具。"
                        },
                    ) { onCheckUpdate() }
                    AboutAction(
                        title = "GitHub",
                        // 用 GitHub 自己的 mark：这一条点开的是仓库，图标该是"哪个站"，
                        // 而不是"这是一条信息"（Info）。Material 图标集里没有品牌图标，
                        // 所以这份 path 来自 Simple Icons（CC0），见 MaterialGlyphs 的注释。
                        icon = MaterialGlyphs.GitHub,
                        summary = PROJECT_URL.removePrefix("https://"),
                        endIcon = MiuixIcons.Symbol.Link.imageVector,
                        endIconSize = 26.dp,
                    ) { openUrl(PROJECT_URL) }
                    AboutActionWithArrow(
                        title = "版权及免责声明",
                        icon = MiuixIcons.Symbol.Info.imageVector,
                    ) { onShowDisclaimer() }
                    // 具体参考了哪些项目不摊在这里，走三级页
                    AboutActionWithArrow(
                        title = "引用",
                        icon = MiuixIcons.Symbol.Info.imageVector,
                    ) { onOpenReferences() }
                }
            }
            item(key = "tail") {
                Spacer(modifier = Modifier.height(bottomPadding + 16.dp))
            }
        }
    }
}

/**
 * 顶部那颗应用图标。
 *
 * 抄 HyperIsland 关于页的 `BackgroundBlendedArtwork`：图本身只是一张**字形遮罩**
 * （`ic_app_mark`，没有白底板也没有颜色），颜色是运行期用 `textureBlur` 把身后那块
 * 动态渐变按 [BlendColorEntry] 那三层混合之后透出来的 —— 也就是应用名那种
 * "logo blend" 效果，只不过一个是字一个是图形。
 *
 * ⚠️ 白底板必须去掉：留着它整块会被刷成一块实心，字形反而看不见。
 *
 * 低端机（`isRuntimeShaderSupported()` 为 false）没有 backdrop，退化成用主题色
 * 渐变刷一遍（[colorfulMask]），至少不会是一块白。
 */
@Composable
private fun BlendedAppMark(
    backdrop: LayerBackdrop?,
    blendColors: List<BlendColorEntry>,
    modifier: Modifier = Modifier,
) {
    val effectModifier = if (backdrop != null) {
        Modifier.textureBlur(
            backdrop = backdrop,
            // 字形本身就是遮罩，外面这层不能再裁圆角，否则边角会被切掉
            shape = RectangleShape,
            blurRadius = 200f,
            noiseCoefficient = 0f,
            colors = BlurDefaults.blurColors(blendColors = blendColors),
            contentBlendMode = BlendMode.DstIn,
        )
    } else {
        val fallback = Brush.linearGradient(
            listOf(
                MiuixTheme.colorScheme.primary,
                MiuixTheme.colorScheme.secondary,
                MiuixTheme.colorScheme.primary,
            ),
        )
        Modifier.colorfulMask(fallback)
    }
    Image(
        painter = appMarkPainter(),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = modifier.then(effectModifier),
    )
}

/**
 * 「用一块刷子按图形的 alpha 上色」——没有 backdrop 时的降级方案。
 *
 * 关键在 `CompositingStrategy.Offscreen`：不先离屏合成的话，`SrcIn` 会连**已画好的
 * 底下那些内容**一起参与混合，结果就是整块屏幕被刷成一片渐变色。
 */
private fun Modifier.colorfulMask(brush: Brush): Modifier = graphicsLayer {
    compositingStrategy = CompositingStrategy.Offscreen
}.drawWithCache {
    onDrawWithContent {
        drawContent()
        drawRect(brush = brush, blendMode = BlendMode.SrcIn)
    }
}

/**
 * 开发者卡片。**一人一行**，行与行之间一条分隔线。
 *
 * ⚠️ 按压反馈在**每一行**上，不在整张卡上：两位开发者各跳各的主页，
 * 卡片整体可点的话就没法区分点的是谁。所以这里用 `clickable` + `LocalIndication`
 * 自己铺反馈，而不是 `Card(onClick = …)`。
 *
 * 尾部的图标是 `>`（[ArrowRight]）而不是 🔗：它点开的是个人主页，
 * 语义上和"跳外链"不一样，HyperIsland 也是这么画的。
 */
@Composable
private fun DeveloperCard() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.defaultColors(),
    ) {
        DEVELOPERS.forEachIndexed { index, developer ->
            if (index > 0) {
                // 分隔线：项目没引入 material3，照概览签到卡那样用一块 1dp 的方块画
                Box(
                    modifier = Modifier
                        .padding(horizontal = 18.dp)
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(MiuixTheme.colorScheme.surfaceVariant),
                )
            }
            DeveloperRow(developer)
        }
    }
}

@Composable
private fun DeveloperRow(developer: Developer) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = LocalIndication.current,
                onClick = { openUrl(developer.url) },
            )
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DeveloperAvatar(avatarUrl = developer.avatarUrl)
        Column(modifier = Modifier.padding(start = 14.dp)) {
            Text(
                text = developer.name,
                fontSize = 19.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Text(
                text = developer.handle,
                modifier = Modifier.padding(top = 1.dp),
                fontSize = 14.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        Spacer(modifier = Modifier.weight(1f))
        Icon(
            imageVector = MiuixIcons.Symbol.ChevronForward.imageVector,
            contentDescription = null,
            modifier = Modifier.size(width = 10.dp, height = 16.dp),
            tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
        )
    }
}

/**
 * 圆形头像。
 *
 * ⚠️ 底圈**永远先画上**，图片叠在它上面（和概览顶栏那个账号头像同一个套路）：
 * 取图失败时留下来的是一个灰圈 + 人像图标，而不是一块让人以为 app 坏了的空白。
 * Coil 的 `AsyncImage` 失败是**静默**的，不给兜底就完全没有痕迹。
 */
@Composable
private fun DeveloperAvatar(avatarUrl: String?) {
    Box(
        modifier = Modifier
            .size(56.dp)
            .clip(CircleShape)
            .border(2.dp, Color.White.copy(alpha = 0.68f), CircleShape)
            .background(MiuixTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (avatarUrl == null) {
            Image(
                painter = developerAvatarPainter(),
                contentDescription = "开发者头像",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            // ⚠️ 兜底的人像图标必须写在 AsyncImage **之前**：Box 里后声明的画在上层，
            // 写在后面就会盖在头像上。AsyncImage 加载成功时会铺满不透明，
            // 这一层自然被挡住；失败 / 还没回来时它就是那块灰圈里的人影。
            Icon(
                imageVector = MiuixIcons.Symbol.Contacts.imageVector,
                contentDescription = null,
                modifier = Modifier.size(22.dp),
                tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
            )
            AsyncImage(
                model = avatarUrl,
                contentDescription = "开发者头像",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

/**
 * 条目。HyperIsland `SettingsAction` 的搬运：`BasicComponent` 负责标题 / 副标题 /
 * 图标 / 点击反馈，外面那层 Card 由调用方给，一张 Card 里可以摞好几条。
 *
 * @param icon 前面的图标，`null` 时不画（引用页就不需要）。
 */
@Composable
internal fun AboutAction(
    title: String,
    icon: ImageVector? = null,
    summary: String? = null,
    endIcon: ImageVector? = null,
    endIconSize: Dp = 26.dp,
    onClick: () -> Unit,
) {
    BasicComponent(
        title = title,
        summary = summary,
        startAction = icon?.let { image -> { AboutIcon(image) } },
        endActions = {
            if (endIcon != null) {
                Icon(
                    imageVector = endIcon,
                    contentDescription = null,
                    modifier = Modifier.size(endIconSize),
                    tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                )
            }
        },
        insideMargin = SettingsItemMargin,
        onClick = onClick,
    )
}

/** 带 `>` 的条目：点开的是下一级页面，不是外链。 */
@Composable
internal fun AboutActionWithArrow(
    title: String,
    icon: ImageVector,
    summary: String? = null,
    onClick: () -> Unit,
) {
    BasicComponent(
        title = title,
        summary = summary,
        startAction = { AboutIcon(icon) },
        endActions = {
            Icon(
                imageVector = MiuixIcons.Symbol.ChevronForward.imageVector,
                contentDescription = null,
                modifier = Modifier.size(width = 10.dp, height = 16.dp),
                tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
            )
        },
        insideMargin = SettingsItemMargin,
        onClick = onClick,
    )
}

/**
 * 条目前面的图标。tint 是 `onBackground`（深色模式下白、浅色下黑），
 * 和 HyperIsland 的 `SettingsIcon` 一致 —— 图标是条目本身的一部分，不是次级信息。
 */
@Composable
private fun AboutIcon(imageVector: ImageVector) {
    Icon(
        imageVector = imageVector,
        contentDescription = null,
        modifier = Modifier.padding(end = 16.dp),
        tint = MiuixTheme.colorScheme.onBackground,
    )
}

/**
 * 组标题。横向 12dp 是为了和卡片对齐（卡片本身也有 12dp 外边距），
 * 再叠上 `SmallTitle` 自己的 18dp，文字正好和卡片里的条目文字在同一条竖线上。
 */
@Composable
internal fun AboutSectionTitle(text: String) {
    SmallTitle(
        text = text,
        // 注意：Modifier.padding 只有 (all)、(horizontal, vertical)、(start, top, end, bottom)
        // 三种重载，没有 (top, horizontal) —— 混着传会编译不过
        modifier = Modifier.padding(start = 12.dp, top = 4.dp, end = 12.dp),
        insideMargin = AboutSectionTitleMargin,
    )
}

private val AboutSectionTitleMargin = PaddingValues(horizontal = 18.dp, vertical = 8.dp)

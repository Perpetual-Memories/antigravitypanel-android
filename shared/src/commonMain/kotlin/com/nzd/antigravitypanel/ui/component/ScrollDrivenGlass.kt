package com.nzd.antigravitypanel.ui.component

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.nzd.antigravitypanel.ui.component.liquid.lens
import com.nzd.antigravitypanel.ui.component.liquid.vibrancy
import com.nzd.antigravitypanel.ui.component.luna.LunaBottomBarMaterial
import com.nzd.antigravitypanel.ui.component.luna.lunaTopBarGlass
import com.nzd.antigravitypanel.ui.theme.isInDarkTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlin.math.roundToInt
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.blur.BackdropEffectScope
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.material.GlassEdgeStrokes
import top.yukonga.miuix.kmp.material.drawEdgeStroke
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.LocalOverScrollState
import kotlin.math.PI
import kotlin.math.pow

/**
 * 滚动驱动的「玻璃显隐」进度，由 RootPage 提供、[TopBarGlassChip] 读取。
 *
 * 取值 0 = 完全透明（页面在顶部），1 = 完全显形（内容已滚过阈值）。
 */
internal val LocalTopBarGlassProgress = staticCompositionLocalOf<State<Float>> { AlwaysVisibleGlass }

/** 没有一级页提供时的默认值：二级页不长滚动玻璃，摆上去就该是完整的一颗。 */
private val AlwaysVisibleGlass: State<Float> = object : State<Float> {
    override val value: Float get() = 1f
}

/**
 * 内容要从顶部滚过多少才让顶栏按钮的玻璃显形。
 *
 * 取 10dp 而不是 0：按下到惯性起来那一帧会有 1~2px 的抖动，
 * 阈值压到 0 会让按钮在手指刚碰到屏幕时就闪一下。
 */
private val TOP_BAR_GLASS_TRIGGER = 10.dp

/**
 * 玻璃胶囊直径。照 NexioSchedule 的 `buttonHeight = 42.dp` ——
 * 比 Miuix `IconButtonDefaults.MinHeight`（40dp，也就是图标的触摸区）大一圈，
 * 玻璃外扩 1dp 才像"玻璃包着按钮"，等大的话看着就是按钮上贴了个圆片。
 */
internal val TOP_BAR_GLASS_SIZE = 42.dp

/**
 * 同一排里两颗玻璃之间的间距。
 *
 * 玻璃直径 42dp、里面图标 24dp，贴着放时两个圆相切，图标看着像一颗连体按钮；
 * 参考实现（NexioSchedule 的 `endAction`）用的是 8dp。
 */
internal val TOP_BAR_GLASS_GAP = 8.dp

private val TOP_BAR_GLASS_BLUR = 8.dp

/** 折射（lens）的两个参数，照参考实现的 `lens(8f.dp.toPx(), 24f.dp.toPx())`。 */
private val TOP_BAR_GLASS_LENS_HEIGHT = 8.dp
private val TOP_BAR_GLASS_LENS_AMOUNT = 24.dp

/**
 * 玻璃底色（叠在模糊之上的那一层纯色）。直接用参考实现写死的两个值：
 * 浅色 `#FAFAFA @0.76` / 深色 `#242424 @0.84`。
 *
 * 之前这里是从主题取 `surface`，但那种"跟着主题走的面色"压在模糊上偏厚，
 * 玻璃的通透感就没了；参考实现用的是**中性灰白 / 中性深灰**，
 * 只负责把底下的内容压暗到能读标题，颜色本身不带主题倾向。
 */
private val GLASS_CONTAINER_LIGHT = Color(0xFFFAFAFA).copy(alpha = 0.76f)
private val GLASS_CONTAINER_DARK = Color(0xFF242424).copy(alpha = 0.84f)

/**
 * 滚动驱动的顶栏按钮玻璃显隐进度：0 = 完全透明，1 = 完全显形。
 *
 * 机制照 NexioSchedule（github.com/HaoZai000/NexioSchedule）的
 * `CollapsibleTopAppBar` + `LiquidTopBarButton`：页面停在顶部时顶栏按钮**没有玻璃底**
 * （只有图标浮在内容上），内容一开始滚动就让玻璃材质随弹簧淡入，滑回顶部再淡出。
 * 逻辑上讲得通 —— 没滚动的时候内容是静止的，图标不需要和背景区分开；
 * 一旦内容从按钮底下穿过去，它才需要"浮"起来。
 *
 * ⚠️ 判据用 Miuix 自己的 `TopAppBarState.contentOffset`，不读列表的 ScrollState：
 *   1. 它和顶栏折叠是同一份量，大标题收没收、小标题出没出都读的这个；
 *   2. 三个一级页各自的列表（LazyColumn / LazyVerticalGrid / 嵌套网格）不用逐一适配；
 *   3. `SmallTopAppBar` 虽然把顶栏钉住（`heightOffsetLimit = 0`，高度不再折叠），
 *      但 Miuix 明确写了 "A pinned small bar retains contentOffset" ——
 *      概览页（摆了账号胶囊时走 SmallTopAppBar）照样能触发。
 *
 * @param scrollBehavior 一级页那一份滚动行为。传 null（二级页）时恒为 1，玻璃常驻。
 */
@Composable
internal fun rememberTopBarGlassProgress(
    scrollBehavior: ScrollBehavior?,
): State<Float> {
    val density = LocalDensity.current
    val triggerPx = with(density) { TOP_BAR_GLASS_TRIGGER.toPx() }
    // Nexio 那份 `OverScrollState` 带 `offset`（能判上下方向），Miuix 0.9.4 只暴露
    // `isOverScrollActive`（javap `OverScrollState`：仅一个 Boolean 字段）。
    // 配合 contentOffset >= 0（在顶部）一起看，等价于 Nexio 的「顶部向下回弹」。
    val overScrollState = LocalOverScrollState.current
    val progress = remember { Animatable(if (scrollBehavior == null) 1f else 0f) }
    LaunchedEffect(scrollBehavior, triggerPx, progress, overScrollState) {
        val state = scrollBehavior?.state ?: return@LaunchedEffect
        // ⚠️ 用 snapshotFlow 订阅，不要拿 derivedStateOf 读进组合：调用方是 RootPage，
        // 它包着 Scaffold 和整张页面，在它身上读布尔状态会让**整页**在每次翻面时重组一次。
        // snapshotFlow 在组合之外订阅，翻面只驱动这几颗小小的玻璃。
        snapshotFlow {
            glassShouldShow(
                contentOffset = state.contentOffset,
                triggerPx = triggerPx,
                overScrollActive = overScrollState.isOverScrollActive,
            )
        }
            .distinctUntilChanged()
            .collect { visible ->
                progress.animateTo(
                    targetValue = if (visible) 1f else 0f,
                    animationSpec = glassProgressSpec(visible),
                )
            }
    }
    return progress.asState()
}

/**
 * 顶栏玻璃该不该显形。**完整照 NexioSchedule `CollapsibleTopAppBar` 的
 * `showButtonShadow`**（两条判据，一个不多一个不少）：
 *
 * 1. 正常滚动：内容从顶部滚过阈值（`contentOffset < -10dp`）。
 * 2. **顶部向下回弹**：`contentOffset >= 0`（内容停在顶部）且正在 overscroll。
 *
 * 第 2 条就是「内容不够长的页面」的正解：那种页面压根滚不动，`contentOffset`
 * 永远是 0，光靠第 1 条的话返回键会一直是个没样式的箭头。加了第 2 条之后，
 * 手指在页面顶部往下拉（overscroll）时玻璃照样淡入 —— 和长页面的行为完全一致，
 * 不用为短页面开「常显」的后门。
 *
 * ⚠️ Miuix 0.9.4 的 `OverScrollState` 没有 `offset` 字段（Nexio 那份是 fork 里加的），
 * 拿不到「向下」这个方向，只有 `isOverScrollActive`。但配上第 2 条的
 * `contentOffset >= 0` 之后，能进这条分支的只有「停在顶部 + 越界」这一种情况，
 * 语义等价。
 */
private fun glassShouldShow(
    contentOffset: Float,
    triggerPx: Float,
    overScrollActive: Boolean,
): Boolean {
    if (contentOffset < -triggerPx) return true
    return contentOffset >= 0f && overScrollActive
}

private const val GLASS_SHOW_RESPONSE = 0.6f
private const val GLASS_HIDE_RESPONSE = 0.4f

/**
 * 显 / 隐走两条不同的弹簧：出现慢一点（response 0.6）、消失快一点（response 0.4）。
 *
 * Folme 的 response 说的是"多久收束"，折成 Compose 的刚度约等于 (2π / response)²；
 * dampingRatio = 1 是临界阻尼、不回弹 —— 按钮底下一层背景如果收尾时在晃，一眼就看得出来。
 */
internal fun glassProgressSpec(showing: Boolean): AnimationSpec<Float> {
    val response = if (showing) GLASS_SHOW_RESPONSE else GLASS_HIDE_RESPONSE
    val stiffness = (2.0 * PI / response).pow(2.0).toFloat()
    return spring(dampingRatio = 1f, stiffness = stiffness)
}

/**
 * 玻璃底下那圈阴影。**照 NexioSchedule 的 `LiquidTopBarButton` 手画**：
 * `android.graphics.Path` 画一个**挖空的环**（外圆 CW + 内圆 CCW）+ `BlurMaskFilter` 柔化，
 * 只画圆外那半圈，阴影不会从半透明的玻璃底下透出来。
 *
 * ⚠️ 不能用 `Modifier.dropShadow` / `Modifier.shadow`：那两个是**图层阴影**
 * （`SimpleDropShadowNode.draw()` 末尾 `Painter.draw(painter, drawScope, size)`，
 * 阴影由 `ShadowContext` 按节点尺寸渲染）。
 *
 * ⚠️ 更关键的是：阴影**必须画在淡入淡出的那颗 graphicsLayer 之外**。
 * 任何带 alpha 的 `graphicsLayer` 都会把内容渲进一块**节点尺寸（40×40）的离屏层**，
 * 画到边界外的阴影会被裁成一个方块 —— 这才是"闪一下方形阴影"的真正原因
 * （换 `dropShadow` 之前也是这个，不是它的锅）。所以这里把阴影挂在外层 Box 上，
 * 材质那层的 alpha 走 `drawBackdrop` 自己的 [layerBlock]。
 *
 * @param glassAlpha 显隐进度。**只缩放阴影的大小**（不透明度恒定），
 *   和参考实现一致：progress 为 0 时环宽和模糊半径都收到 0，自然就看不见了。
 * @param capsule 是不是一条**横向胶囊**（账号信息那颗）。默认的圆形阴影是按
 *   `minDimension / 2` 算半径的，套在一条 160dp 宽的胶囊上会在正中间画一个小圆环；
 *   胶囊要走矩形圆角环，半径同样取高度的一半。
 */
internal expect fun Modifier.glassDropShadow(
    glassAlpha: Float,
    darkTheme: Boolean,
    capsule: Boolean = false,
): Modifier

/**
 * 顶栏按钮的圆形玻璃底。
 *
 * 只负责画背景，**不接管任何手势**：里面还是原来的 `IconButton` / 筛选菜单，
 * 它们的点击、涟漪、下拉锚点一个都不用改 —— 层和层之间不抢事件。
 *
 * 淡入淡出的只有玻璃这一层，**图标始终保持全可见**：整颗节点连图标一起透明的话，
 * 未滚动时顶栏看上去就像少了几个按钮 —— 参考实现也是把材质层单独撇出来的。
 */
@Composable
internal fun TopBarGlassChip(
    modifier: Modifier = Modifier,
    size: Dp = TOP_BAR_GLASS_SIZE,
    progress: State<Float> = LocalTopBarGlassProgress.current,
    content: @Composable BoxScope.() -> Unit,
) {
    val glassAlpha = progress.value
    val darkTheme = isInDarkTheme()
    // backdrop 为 null 有两种情况：设备拿不到 RuntimeShader，或者用户关了磨砂。
    // 两种都退化成一块半透明圆片 —— 遮挡力够用，只是没有模糊。
    val backdrop = LocalBarBlurBackdrop.current
    val containerColor = if (darkTheme) GLASS_CONTAINER_DARK else GLASS_CONTAINER_LIGHT
    // ⚠️ DrawBackdropElement 的字段是**按引用比较**的，而它的 update() 结尾无条件
    // invalidateDrawCache()：这部分 lambda 每次重组都新建的话，动画期间每个玻璃节点
    // 都会被推着 update 一整轮。底色很少变，按它当 key 记住就能常驻。
    val onDrawSurface: (DrawScope.() -> Unit)? = remember(containerColor) {
        { drawCircle(containerColor) }
    }
    // 边缘光：0.9.5 起由 `drawBackdrop` 的 onDrawFront 调 `drawEdgeStroke` 绘制，
    // 玻璃类小圆片对应的预设就是 GlassEdgeStrokes.Small（有 light / dark 两版）。
    val edgeStroke = if (darkTheme) GlassEdgeStrokes.SmallDark else GlassEdgeStrokes.SmallLight

    Box(
        // 阴影挂在外层：**不能**放在下面材质那颗 graphicsLayer 里 ——
        // 那层是节点尺寸（42×42）的离屏层，画到边界外的阴影会被裁成一个方块。
        modifier = modifier
            .size(size)
            .glassDropShadow(glassAlpha = glassAlpha, darkTheme = darkTheme),
        contentAlignment = Alignment.Center,
    ) {
        val material = if (backdrop != null) {
            Modifier.drawBackdrop(
                backdrop = backdrop,
                shape = GlassShapeBlock,
                effects = GlassEffects,
                onDrawFront = { drawEdgeStroke(GlassShapeBlock(), edgeStroke, alpha = glassAlpha) },
                // 材质自己那一层的 alpha：参考实现就是这么写的（`layerBlock` 只写 alpha）。
                // 这层是**材质自己**的大小，它不往边界外画，所以不会触发上面那个裁剪问题。
                layerBlock = { alpha = glassAlpha },
                onDrawSurface = onDrawSurface,
            )
        } else {
            Modifier
                .graphicsLayer { alpha = glassAlpha }
                .background(color = containerColor, shape = CircleShape)
        }
        Box(modifier = Modifier.size(size).then(material))
        content()
    }
}

/**
 * 顶栏玻璃用哪套材质。
 *
 * 两套都要 backdrop（采样源），区别只在"拿到背景像素之后怎么改"：
 * - [Nexio]：`vibrancy + blur + lens`，边缘折射是靠一个位移量做的；
 * - [Luna]：三层颜色混合 + SDF 超椭圆折射 + 双光源边缘光（Luna v1.1.3 的柔光玻璃）。
 *
 * wiki 页用 [Luna]：那一页背后就是一整颗网页，只有这套材质的折射 / 低频颜色采样
 * 才压得住五颜六色的页面；其余页面背景是卡片和留白，用 [Nexio] 更轻。
 */
internal enum class TopBarGlassMaterial {
    Nexio,
    Luna,
}

/**
 * 顶栏右侧那颗**胶囊**玻璃底，里面横排好几颗按钮（刷新 / 倒退 / 更多）。
 *
 * 和 [TopBarGlassChip] 的唯一区别是形状：圆给单颗图标用，胶囊给一组用 ——
 * 一组按钮共用一条底边，读起来是"一个工具栏"，而不是几颗各飘各的圆。
 *
 * 高度仍然钉在 [TOP_BAR_GLASS_SIZE]，这样左右两侧视觉重量对得上。
 */
@Composable
internal fun TopBarGlassCapsule(
    modifier: Modifier = Modifier,
    height: Dp = TOP_BAR_GLASS_SIZE,
    progress: State<Float> = LocalTopBarGlassProgress.current,
    material: TopBarGlassMaterial = TopBarGlassMaterial.Nexio,
    content: @Composable RowScope.() -> Unit,
) {
    val glassAlpha = progress.value
    val darkTheme = isInDarkTheme()
    val backdrop = LocalBarBlurBackdrop.current
    val containerColor = if (darkTheme) GLASS_CONTAINER_DARK else GLASS_CONTAINER_LIGHT
    // ⚠️ 半径必须**在绘制时**按当前 size 算：drawRoundRect 的默认 size 取 DrawScope
    // 的 size，提到 remember 里就等于拿组合期那一帧的宽高，胶囊宽度一变就崩。
    val onDrawSurface: (DrawScope.() -> Unit)? = remember(containerColor) {
        {
            drawRoundRect(
                color = containerColor,
                cornerRadius = CornerRadius(size.minDimension / 2f),
            )
        }
    }
    // 和 [TopBarGlassChip] 同一支边缘光：胶囊两端是半圆，边缘光要跟着走一圈。
    val edgeStroke = if (darkTheme) GlassEdgeStrokes.SmallDark else GlassEdgeStrokes.SmallLight

    Box(
        // 阴影同样挂在外层：胶囊比圆更容易被裁 —— 两端圆弧处的柔光最明显。
        modifier = modifier
            .height(height)
            .glassDropShadow(glassAlpha = glassAlpha, darkTheme = darkTheme),
        contentAlignment = Alignment.Center,
    ) {
        val materialModifier = when {
            // Luna 柔光玻璃：三层颜色 + 折射 + 双光源 rim。**必须有 backdrop**，
            // 没有采样源时它画出来只是色片，不如直接走下面的兜底。
            backdrop != null && material == TopBarGlassMaterial.Luna -> Modifier.lunaTopBarGlass(
                backdrop = backdrop,
                darkTheme = darkTheme,
                material = LunaBottomBarMaterial.SoftLightGlass,
                shape = CapsuleShape,
                alpha = glassAlpha,
            )

            backdrop != null -> Modifier.drawBackdrop(
                backdrop = backdrop,
                shape = CapsuleShapeBlock,
                effects = GlassEffects,
                onDrawFront = { drawEdgeStroke(CapsuleShapeBlock(), edgeStroke, alpha = glassAlpha) },
                layerBlock = { alpha = glassAlpha },
                onDrawSurface = onDrawSurface,
            )

            else -> Modifier
                .graphicsLayer { alpha = glassAlpha }
                .background(color = containerColor, shape = CapsuleShape)
        }
        Row(
            modifier = Modifier.height(height).then(materialModifier),
            verticalAlignment = Alignment.CenterVertically,
            content = content,
        )
    }
}

/** 形状同样必须是稳定常量：`drawBackdrop` 按引用比较 shape。 */
private val CapsuleShapeBlock: () -> Shape = { CapsuleShape }

private val CapsuleShape: Shape = RoundedCornerShape(percent = 50)

/**
 * 顶栏左侧**账号胶囊**的玻璃底：尺寸跟着内容走。
 *
 * 和 [TopBarGlassCapsule] 的区别只有一个：那个是给一排等高的图标按钮用的（高度钉死
 * [TOP_BAR_GLASS_SIZE]），这个要给"头像 + 昵称 + 分区"这种**宽度随昵称变化**的胶囊当底，
 * 所以尺寸完全由 [content] 决定，玻璃用 `matchParentSize` 铺满。
 *
 * 材质管线、底色、边缘光、阴影参数全部复用上面那几颗按钮的那一套 —— 这样滚动时
 * 左右两边是**同一个进度、同一条曲线**，不会一边先亮一边后亮。
 *
 * ⚠️ 阴影必须走 `capsule = true`：默认那份阴影是按 `minDimension / 2` 画圆的，
 * 套在 160dp 宽的胶囊上会在正中间画一个小圆环。
 */
@Composable
internal fun TopBarGlassCapsuleSurface(
    modifier: Modifier = Modifier,
    progress: State<Float> = LocalTopBarGlassProgress.current,
    content: @Composable BoxScope.() -> Unit,
) {
    val glassAlpha = progress.value
    val darkTheme = isInDarkTheme()
    val backdrop = LocalBarBlurBackdrop.current
    val containerColor = if (darkTheme) GLASS_CONTAINER_DARK else GLASS_CONTAINER_LIGHT
    // 半径在绘制期按当前 size 算（理由同 [TopBarGlassCapsule] 的 onDrawSurface）
    val onDrawSurface: (DrawScope.() -> Unit)? = remember(containerColor) {
        {
            drawRoundRect(
                color = containerColor,
                cornerRadius = CornerRadius(size.minDimension / 2f),
            )
        }
    }
    val edgeStroke = if (darkTheme) GlassEdgeStrokes.SmallDark else GlassEdgeStrokes.SmallLight

    Box(
        modifier = modifier.glassDropShadow(
            glassAlpha = glassAlpha,
            darkTheme = darkTheme,
            capsule = true,
        ),
    ) {
        val material = if (backdrop != null) {
            Modifier
                .matchParentSize()
                .drawBackdrop(
                    backdrop = backdrop,
                    shape = CapsuleShapeBlock,
                    effects = GlassEffects,
                    onDrawFront = { drawEdgeStroke(CapsuleShapeBlock(), edgeStroke, alpha = glassAlpha) },
                    layerBlock = { alpha = glassAlpha },
                    onDrawSurface = onDrawSurface,
                )
        } else {
            Modifier
                .matchParentSize()
                .graphicsLayer { alpha = glassAlpha }
                .background(color = containerColor, shape = CapsuleShape)
        }
        // 玻璃先画、内容后画：玻璃是"底"，不能压住头像和昵称
        Box(modifier = material)
        content()
    }
}

/**
 * `drawBackdrop` 的 shape / effects 是**按引用比较**的：lambda 每次重组都新建的话，
 * 那个节点会跟着 update → invalidateDraw，糊的采样层等于每帧重新录一遍。
 * 这两个都不依赖组合状态，提到顶层当常量就永远不会变。
 */
private val GlassShapeBlock: () -> Shape = { CircleShape }

/**
 * 玻璃的材质管线，和参考实现 `LiquidTopBarButton` 的三步一致：
 * `vibrancy()` 提饱和 → `blur(8dp)` → `lens(...)` 加边缘折射。
 *
 * 之前少了 lens：模糊是有的，但圆边没有那圈折射，看着就是"一块糊了的圆"，
 * 不像玻璃 —— lens 带来的边缘弯折才是液态玻璃最显眼的特征。
 */
private val GlassEffects: BackdropEffectScope.() -> Unit = {
    vibrancy()
    blur(TOP_BAR_GLASS_BLUR.toPx())
    lens(TOP_BAR_GLASS_LENS_HEIGHT.toPx(), TOP_BAR_GLASS_LENS_AMOUNT.toPx())
}

package com.nzd.antigravitypanel.ui.component.luna

import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.blur.BackdropEffectScope
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.material.asBrush
import top.yukonga.miuix.kmp.blur.blur
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.blur.noiseDither
import top.yukonga.miuix.kmp.blur.runtimeShaderEffect
import top.yukonga.miuix.kmp.material.RuntimeShader
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min

/**
 * Luna v1.5.2 玻璃材质的实际实现。
 *
 * 与 v1.1.3 的差异集中在 `LunaGlassLook`（ior / edgeWidth / edgeThickness / blurRadius /
 * reflectOffset）和主 shader（`LunaGlassShader.kt`）；渲染管线与 uniform 布局不变。
 *
 * ⚠️ 这条路径**必须**有 backdrop：材质是"从后面那块层上采样再改"，没有采样源时
 * 画出来的只是一块色片。调用方（`TopBarGlassCapsule`）负责在 backdrop 为 null 时
 * 退回不透明底色。
 *
 * ⚠️ `drawBackdrop` 的 `shape` / `effects` 是**按引用比较**的：lambda 每次重组新建
 * 就会让那个节点 update → 把采样层重录一遍。所以这里全部走 `remember`。
 */
@Composable
internal actual fun Modifier.lunaTopBarGlass(
    backdrop: LayerBackdrop,
    darkTheme: Boolean,
    material: LunaBottomBarMaterial,
    shape: Shape,
    alpha: Float,
): Modifier {
    if (!isRuntimeShaderSupported()) return this
    val baseLook = if (darkTheme) LunaGlassLook.Dark else LunaGlassLook.Light
    val look = remember(baseLook, material) { baseLook.forMaterial(material) }
    val rimShader = remember(material) {
        if (material == LunaBottomBarMaterial.SoftLightGlass) {
            RuntimeShader(LUNA_RIM_SHADER)
        } else {
            null
        }
    }
    val shapeBlock: () -> Shape = remember(shape) { { shape } }
    val effects = remember(look, material, alpha) {
        val block: BackdropEffectScope.() -> Unit = { lunaEffects(look, material, alpha) }
        block
    }
    val surface = remember(rimShader, look, shape, alpha) {
        rimShader?.let { shader ->
            val block: DrawScope.() -> Unit = { drawLunaRim(shader, look, shape, alpha) }
            block
        }
    }
    return drawBackdrop(
        backdrop = backdrop,
        shape = shapeBlock,
        effects = effects,
        onDrawSurface = surface,
    )
}

private const val LUNA_NOISE = 0.0045f
private const val SOURCE_DENSITY = 3f
private const val OVERSPILL_DP = 3f
private const val SMOOTHING = 1f

/** Luna 的 `GlassInner.tint`；tintStrength=0，但 rim 会把这个颜色当作表面色。 */
private val LUNA_SURFACE = Color(0.9f, 0.9f, 0.9f)

private fun BackdropEffectScope.lunaEffects(
    look: LunaGlassLook,
    material: LunaBottomBarMaterial,
    layerAlpha: Float,
) {
    if (!isRuntimeShaderSupported()) return
    noiseDither(LUNA_NOISE)
    blur(look.blurRadius.dp.toPx())
    lunaColorLayers(look, layerAlpha)
    if (material == LunaBottomBarMaterial.SoftLightGlass) {
        lunaMain(look, layerAlpha)
    }
}

/**
 * `wt0.o` 在 `g06.e`（浅色）/ `g06.f`（深色）基础上重建的 GlassMaterial。
 * 三层模式固定为 PlusDarker → SoftLight → HardLight，透明度再乘 GlassLook 的三项系数。
 */
private fun BackdropEffectScope.lunaColorLayers(look: LunaGlassLook, layerAlpha: Float) {
    val dark = look == LunaGlassLook.Dark
    val first = Color(if (dark) 0x1A000000L else 0x05000000L)
    val second = Color(if (dark) 0x996C6C6CL else 0x99FFFFFFL)
    val third = Color(if (dark) 0x99060606L else 0x99FFFFFFL)
    val surfaceAlpha = layerAlpha.coerceIn(0f, 1f)
    val firstAlpha = first.alpha * look.layer1Alpha * surfaceAlpha
    val secondAlpha = second.alpha * look.layer2Alpha * surfaceAlpha
    val thirdAlpha = third.alpha * look.layer3Alpha * surfaceAlpha

    runtimeShaderEffect("MiuixGlassColorBlend", LUNA_COLOR_BLEND_SHADER, "child") {
        setFloatUniform("in_blend0", first.red, first.green, first.blue, firstAlpha)
        setFloatUniform("in_blend1", second.red, second.green, second.blue, secondAlpha)
        setFloatUniform("in_blend2", third.red, third.green, third.blue, thirdAlpha)
        setFloatUniform("in_blendMode", 1f, 3f, 4f, 3f)
    }
}

/** Luna `b06` / `f26`：降采样层上的完整折射、反射与低频颜色采样。 */
private fun BackdropEffectScope.lunaMain(look: LunaGlassLook, layerAlpha: Float) {
    val width = size.width
    val height = size.height
    if (width <= 0f || height <= 0f) return

    val scale = downscaleFactor.coerceAtLeast(1f)
    val sourceScale = density / SOURCE_DENSITY
    val textureWidth = ((width + padding * 2f) / scale).coerceAtLeast(1f)
    val textureHeight = ((height + padding * 2f) / scale).coerceAtLeast(1f)
    val edgeFullPx = (look.edgeWidth * sourceScale).coerceAtLeast(1f)
    val wideReach = 500f * sourceScale / scale
    val wideRadiusX = min(wideReach, textureWidth * 0.5f)
    val wideRadiusY = min(wideReach, textureHeight * 0.5f)
    val wideCollapse = (
        wideReach / (max(width, height) * 0.5f / scale).coerceAtLeast(1f)
        ).coerceIn(0f, 1f)
    val radii = cornerRadii(shape, size, this, layoutDirection)
        ?.let { r -> FloatArray(4) { r[it] / scale } }
        ?: floatArrayOf(0f, 0f, 0f, 0f)

    runtimeShaderEffect("MiuixGlass", LUNA_GLASS_SHADER, "child") {
        setFloatUniform("in_size", width / scale, height / scale)
        setFloatUniform("in_pad", padding / scale, padding / scale)
        setFloatUniform("in_maxCoord", textureWidth - 0.5f, textureHeight - 0.5f)
        setFloatUniform("in_radii", radii[0], radii[1], radii[2], radii[3])
        setFloatUniform("in_smoothing", SMOOTHING)
        setFloatUniform(
            "in_alphaEdge",
            layerAlpha.coerceIn(0f, 1f),
            edgeFullPx / scale,
            look.edgeThickness * sourceScale / scale,
            look.reflectOffset * sourceScale / scale,
        )
        setFloatUniform(
            "in_iorRefl",
            look.ior,
            look.reflectStrength,
            look.reflectLighten,
            look.colorPow,
        )
        setFloatUniform("in_tint", LUNA_SURFACE.red, LUNA_SURFACE.green, LUNA_SURFACE.blue, 0f)
        setFloatUniform("in_whiteMixBg", look.colorWhite, 0f, look.bgSaturation, 0f)
        setFloatUniform("in_darker", 0.6f, 0.8f, 0f, 0f)
        setFloatUniform("in_lightDir", -0.4f, 0.6f, -0.8f, 1.4f * PI.toFloat())
        setFloatUniform(
            "in_lightAmt",
            1.4f,
            0.8f,
            look.curveAmount,
            OVERSPILL_DP * density / scale,
        )
        setFloatUniform("in_lumCurve", 0.5f, 1f, 0f, 1f)
        setFloatUniform(
            "in_satBri",
            look.saturation,
            look.brightness,
            0f,
            look.unShade.coerceIn(0f, 1f),
        )
        setFloatUniform("in_edgePow", 2.5f, wideRadiusX, wideRadiusY, wideCollapse)
    }
}

/** Luna `c06`：只在柔光档执行的全分辨率 rim，BlendMode.Plus。 */
private fun DrawScope.drawLunaRim(
    shader: RuntimeShader,
    look: LunaGlassLook,
    shape: Shape,
    layerAlpha: Float,
) {
    if (layerAlpha <= 0f || size.width <= 0f || size.height <= 0f) return
    if (look.unShade >= 0.999f) return

    val edge = (look.edgeWidth * density / SOURCE_DENSITY)
        .coerceAtLeast(1f)
        .coerceAtMost(size.minDimension * 0.5f)
    val radii = cornerRadii(shape, size, this, layoutDirection)
        ?: floatArrayOf(0f, 0f, 0f, 0f)
    shader.setFloatUniform("in_size", size.width, size.height)
    shader.setFloatUniform("in_radii", radii[0], radii[1], radii[2], radii[3])
    shader.setFloatUniform("in_smoothing", SMOOTHING)
    shader.setFloatUniform("in_rimEdge", edge, 2.5f, layerAlpha, 0f)
    shader.setFloatUniform("in_lightDir", -0.4f, 0.6f, -0.8f, 1.4f * PI.toFloat())
    shader.setFloatUniform("in_lightAmt", 1.4f, 0.8f, 0f, 0f)
    shader.setFloatUniform(
        "in_surface",
        LUNA_SURFACE.red,
        LUNA_SURFACE.green,
        LUNA_SURFACE.blue,
        1f,
    )
    drawRect(brush = shader.asBrush(), blendMode = BlendMode.Plus)
}

/** 四角半径：start/end 按 RTL 交换，并夹到短边的一半。 */
private fun cornerRadii(
    shape: Shape,
    size: Size,
    density: Density,
    layoutDirection: LayoutDirection,
): FloatArray? {
    val corner = shape as? CornerBasedShape ?: return null
    val maxRadius = size.minDimension / 2f
    val ltr = layoutDirection == LayoutDirection.Ltr
    val topLeft = if (ltr) corner.topStart else corner.topEnd
    val topRight = if (ltr) corner.topEnd else corner.topStart
    val bottomRight = if (ltr) corner.bottomEnd else corner.bottomStart
    val bottomLeft = if (ltr) corner.bottomStart else corner.bottomEnd
    return floatArrayOf(
        topLeft.toPx(size, density).coerceIn(0f, maxRadius),
        topRight.toPx(size, density).coerceIn(0f, maxRadius),
        bottomRight.toPx(size, density).coerceIn(0f, maxRadius),
        bottomLeft.toPx(size, density).coerceIn(0f, maxRadius),
    )
}

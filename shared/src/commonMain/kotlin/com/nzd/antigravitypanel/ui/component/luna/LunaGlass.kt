package com.nzd.antigravitypanel.ui.component.luna

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Shape
import top.yukonga.miuix.kmp.blur.LayerBackdrop

/**
 * Luna v1.5.2 的玻璃材质（从 GlassPoc 的复刻成果搬过来的那颗，1.5.2 参数已同步）。
 *
 * 管线：`noiseDither(0.0045)` → `blur(look.blurRadius)`（柔光 11dp / 轻透磨砂 6dp）→
 * `g06.e/f` 三层颜色混合（PlusDarker → SoftLight → HardLight）→ 柔光档再跑 `MiuixGlass`
 * 主 shader（SDF 超椭圆折射 + 反射 + 双光源 + 大半径颜色采样，ior 2 / 宽 55 / 厚 40 /
 * reflectOffset 0）与全分辨率 rim 高光。
 *
 * 和原先那套 Nexio 材质（`vibrancy + blur + lens`）的区别：
 * - 那套只有"糊 + 边缘折射"，观感是一块磨砂圆片；
 * - 这套有三层颜色混合和两段着色器，边缘是**带光照方向**的高光，中间还有一层
 *   低频颜色采样，才像一块真的玻璃。
 *
 * ⚠️ 必须放在 androidMain（actual 里用了 `RuntimeShader.asBrush()`，那是平台扩展）。
 *
 * @param backdrop 顶栏背后那块已经录好的层。**不能为 null** —— 没有采样源时
 *   这一页该退回不透明底色，而不是画一颗"玻璃"。
 * @param material 材质档位。wiki 页固定用 [LunaBottomBarMaterial.SoftLightGlass]。
 * @param alpha 材质整体不透明度。wiki 页的玻璃常驻，恒为 1。
 */
@Composable
internal expect fun Modifier.lunaTopBarGlass(
    backdrop: LayerBackdrop,
    darkTheme: Boolean,
    material: LunaBottomBarMaterial,
    shape: Shape,
    alpha: Float = 1f,
): Modifier

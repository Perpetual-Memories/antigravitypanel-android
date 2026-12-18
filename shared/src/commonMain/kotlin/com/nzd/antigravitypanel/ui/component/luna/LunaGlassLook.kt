package com.nzd.antigravitypanel.ui.component.luna

/** Luna 设置页的两档底栏材质；与浅色/深色参数是两条独立维度。 */
internal enum class LunaBottomBarMaterial {
    /** 轻透磨砂：x46(9) 在柔光关闭时应用到基础 look 上（ior 2 / 宽 70 / 厚 40 / 模糊 6）。 */
    ClearFrosted,

    /** 柔光玻璃：基础 look（ior 2 / 宽 55 / 厚 40 / 模糊 11），完整主 shader + rim。 */
    SoftLightGlass,
}

/**
 * Luna v1.5.2（内置 Miuix 0.9.5）的 `GlassLook`：16 个可调光学/材质参数。
 *
 * 数值取自 APK `nu6.a` / `nu6.b` 两个静态实例（`oy6.d/e` 的默认值）。
 * ⚠️ 它们由**浅色/深色主题**选择，不是设置页的两档材质；两档材质的差异在
 * `wt0`/`cdi` 那一步用 `x46(9)` 再改一部分字段（见 [forMaterial]）。
 *
 * v1.1.3 → v1.5.2 的变化（均来自 `nu6` 与 `cdi` 的反编译）：
 * - ior 8.0 → **2.0**；
 * - edgeWidth 100（浅）/ 85（深）→ **55**（两档统一）；
 * - edgeThickness 60 / 65 → **40**（两档统一）；
 * - reflectOffset 600 → **0**（`cdi` 构造 `pt6(..., 0.0f)`，`su6` 的 in_alphaEdge.w 恒为 0）；
 * - blurRadius 仍为 11（柔光）/ 6（轻透磨砂），layer α 仍为 0.1/0.8/0.6 与 0.065/0.45/1.0。
 * - colorMix 仍为 0（`ju6` 的 colorMix=0.0f，不启用与 `colorWhite` 的混合）；
 * - 固定项：edgePow=2.5、lightIntensity=1.4、lightOpposite=0.8、lightAngleRange=1.4。
 *
 * ⚠️ `GlassLook.toString` 里仍然打印 `reflectOffset=0.0` 和 `bgBurn=0 / darker=0`，
 * 因为这两项已从 look 里固定；`reflectLighten` 在轻透磨砂路径被 `x46(9)` 重置回 0.3。
 */
internal data class LunaGlassLook(
    val ior: Float,
    val edgeWidth: Float,
    val edgeThickness: Float,
    val reflectLighten: Float,
    val reflectStrength: Float,
    val saturation: Float,
    val brightness: Float,
    val colorWhite: Float,
    val colorPow: Float,
    val bgSaturation: Float,
    val unShade: Float,
    val curveAmount: Float,
    val blurRadius: Float,
    val layer1Alpha: Float,
    val layer2Alpha: Float,
    val layer3Alpha: Float,
    /** 新版的反射采样位移；`pt6` 里恒为 0（旧版固定 600）。 */
    val reflectOffset: Float = 0f,
) {
    /**
     * 按设置页的底栏材质取实际参数。
     *
     * `x46(9)`（`nu6.e`）：若柔光开关打开（`oy6.a == true`）直接返回基础 look；
     * 否则 `mu6.a(look, 2.0f, 70.0f, 40.0f, 6.0f, 7864256)`：ior=2、edgeWidth=70、
     * edgeThickness=40、blurRadius=6，mask 未保留 reflectLighten（回落 0.3）。
     */
    fun forMaterial(material: LunaBottomBarMaterial): LunaGlassLook =
        if (material == LunaBottomBarMaterial.SoftLightGlass) {
            this
        } else {
            copy(
                ior = 2f,
                edgeWidth = 70f,
                edgeThickness = 40f,
                reflectLighten = 0.3f,
                blurRadius = 6f,
                reflectOffset = 0f,
            )
        }

    companion object {
        /** `nu6.a`：浅色主题。 */
        val Light = LunaGlassLook(
            ior = 2.0f,
            edgeWidth = 55f,
            edgeThickness = 40f,
            reflectLighten = 0.30f,
            reflectStrength = 0.45f,
            saturation = 2.2f,
            brightness = 0.03f,
            colorWhite = 0.60f,
            colorPow = 2.0f,
            bgSaturation = 0f,
            unShade = 0.30f,
            curveAmount = 0f,
            blurRadius = 11f,
            layer1Alpha = 0.10f,
            layer2Alpha = 0.80f,
            layer3Alpha = 0.60f,
        )

        /** `nu6.b`：深色主题。 */
        val Dark = LunaGlassLook(
            ior = 2.0f,
            edgeWidth = 55f,
            edgeThickness = 40f,
            reflectLighten = 0.45f,
            reflectStrength = 0.10f,
            saturation = 0.6f,
            brightness = 0.30f,
            colorWhite = 0.70f,
            colorPow = 1.6f,
            bgSaturation = 2.0f,
            unShade = 0f,
            curveAmount = 0.2f,
            blurRadius = 11f,
            layer1Alpha = 0.065f,
            layer2Alpha = 0.45f,
            layer3Alpha = 1.0f,
        )
    }
}

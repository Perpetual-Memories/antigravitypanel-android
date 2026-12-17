package com.nzd.antigravitypanel.ui.component.luna

/** Luna 设置页的两档底栏材质；与浅色/深色参数是两条独立维度。 */
internal enum class LunaBottomBarMaterial {
    /** 11dp 模糊 + 三层颜色混合，不跑折射/光照主 shader 和 rim。 */
    ClearFrosted,

    /** 在清透磨砂的底之上，再跑完整玻璃主 shader 和全分辨率 rim。 */
    SoftLightGlass,
}

/**
 * Luna v1.1.3 的 `GlassLook`：14 个光学参数。
 *
 * 数值直接取自 APK 里 `hh7.r` / `hh7.s` 两个静态实例。
 * ⚠️ 它们由 `wt0.o` 按**浅色/深色主题**选择，不是设置页的两档材质。
 *
 * 固定项不在这个类里：ior=8.0、edgePow=2.5、reflectOffset=600、
 * lightIntensity=1.4、lightOpposite=0.8、lightAngleRange=1.4、
 * bgBurn=0、darker=0、blurRadius=11。
 */
internal data class LunaGlassLook(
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
    val layer1Alpha: Float,
    val layer2Alpha: Float,
    val layer3Alpha: Float,
) {
    companion object {
        /** `hh7.r`：浅色主题。 */
        val Light = LunaGlassLook(
            edgeWidth = 100f,
            edgeThickness = 60f,
            reflectLighten = 0.30f,
            reflectStrength = 0.45f,
            saturation = 2.2f,
            brightness = 0.03f,
            colorWhite = 0.60f,
            colorPow = 2.0f,
            bgSaturation = 0f,
            unShade = 0.30f,
            curveAmount = 0f,
            layer1Alpha = 0.10f,
            layer2Alpha = 0.80f,
            layer3Alpha = 0.60f,
        )

        /** `hh7.s`：深色主题。 */
        val Dark = LunaGlassLook(
            edgeWidth = 85f,
            edgeThickness = 65f,
            reflectLighten = 0.45f,
            reflectStrength = 0.10f,
            saturation = 0.6f,
            brightness = 0.30f,
            colorWhite = 0.70f,
            colorPow = 1.6f,
            bgSaturation = 2.0f,
            unShade = 0f,
            curveAmount = 0.2f,
            layer1Alpha = 0.065f,
            layer2Alpha = 0.45f,
            layer3Alpha = 1.0f,
        )
    }
}

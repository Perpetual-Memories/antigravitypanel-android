// 反重力数据面板 · 业务模块
// Compose Multiplatform 工程，当前只保留 android 目标（commonMain + androidMain）

plugins {
    alias(libs.plugins.androidKotlinMultiplatformLibrary)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.ksp)
}

kotlin {
    android {
        androidResources.enable = true
        buildToolsVersion = "37.0.0"
        compileSdk {
            // CMP 1.13 / Miuix 0.9.5 依赖的 androidx.compose 1.13.0 要求 compileSdk >= 37.1
            version = release(37) {
                minorApiLevel = 2
            }
        }
        minSdk = 33
        namespace = "com.nzd.antigravitypanel.shared"

        // 新 Android-KMP 插件默认不开测试，必须显式 opt-in；
        // 开启后源码集叫 androidHostTest（不是老的 androidUnitTest）
        withHostTest { }
    }

    compilerOptions {
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }

    sourceSets {
        commonMain {
            dependencies {
                // Miuix：所有 miuix-* 模块必须同版本号。
                // 导航走 androidx navigation3，不用 miuix-navigation3-ui（它也只发到 0.9.3）。
                api(libs.miuix.ui)
                api(libs.miuix.preference)
                api(libs.miuix.blur)
                // 0.9.5 把 isRuntimeShaderSupported / RuntimeShader / asBrush / EdgeStroke 搬进了 material
                api(libs.miuix.material)
                implementation(libs.miuix.glass)
                implementation(libs.miuix.icons.symbol)
                implementation(libs.miuix.squircle)

                implementation(libs.jetbrains.compose.runtime)
                implementation(libs.jetbrains.compose.foundation)
                implementation(libs.jetbrains.compose.ui)
                implementation(libs.jetbrains.compose.animation)
                implementation(libs.jetbrains.compose.window.size)
                implementation(libs.jetbrains.lifecycle.runtime.compose)

                implementation(libs.androidx.navigation3.runtime)
                implementation(libs.androidx.navigation3.ui)
                implementation(libs.androidx.navigationevent)

                implementation(libs.vico.compose)

                // 掉落物图标是官方 CDN 上的 PNG，得现拉现画
                implementation(libs.coil.compose)

                // Ktor：引擎不放 commonMain，见下面的 androidMain
                implementation(libs.ktor.client.core)
                implementation(libs.ktor.client.content.negotiation)
                implementation(libs.ktor.client.logging)
                implementation(libs.ktor.serialization.kotlinx.json)
                api(libs.kotlinx.serialization.json)

                implementation(libs.kotlinx.coroutines.core)

                // 首启引导：照搬 NexioSchedule OOBE 的外观 —— 玻璃按钮 / 卡片 / 连续圆角走
                // NexioUI + SoftGlass（JitPack，Apache-2.0），页面顶部动画插图走 compottie。
                implementation(libs.nexioui)
                implementation(libs.softglass)
                implementation(libs.compottie.lite)
                implementation(libs.compose.components.resources)

                // Room：KMP 版，commonMain 直接可用，驱动用 bundled（跨平台一致）
                implementation(libs.androidx.room.runtime)
                implementation(libs.androidx.sqlite.bundled)
            }
        }

        androidMain {
            dependencies {
                implementation(libs.ktor.client.okhttp)
                // Coil 3 的网络取图器（OkHttp 引擎，和 Ktor 那边共用 OkHttp 依赖）
                implementation(libs.coil.network.okhttp)
                implementation(libs.androidx.security.crypto)
                // 实验性功能的「导入 JSON」要用系统的 SAF 文件选择器
                implementation(libs.androidx.activity)
                // 扫码登录：相机预览 + ZXing 解码。这两个都是纯 android 库，
                // 不能进 commonMain（将来加桌面目标时 commonMain 会连带把相机拖过去）
                implementation(libs.androidx.camera.core)
                implementation(libs.androidx.camera.camera2)
                implementation(libs.androidx.camera.lifecycle)
                implementation(libs.androidx.camera.view)
                implementation(libs.zxing.core)
                // wiki 的客户端标记要在文档创建时注入（对齐桌面端的 initialization_script）
                implementation(libs.androidx.webkit)
                // GoMobile 生成的应用宝微信协议库；源码在根目录 yyb-mobile。
                implementation(files("libs/yyb-mobile.aar"))
            }
        }

        // 名字在不同 KGP/AGP 组合下可能是 androidHostTest 或 androidUnitTest，
        // 而且类型安全访问器未必生成，这里按名字找，两个都兜住
        for (name in listOf("androidHostTest", "androidUnitTest")) {
            findByName(name)?.apply {
                kotlin.srcDir("src/hostTest")
                dependencies {
                    implementation(kotlin("test"))
                    implementation(libs.kotlinx.coroutines.core)
                }
            }
        }
    }
}

dependencies {
    // Room 的 KSP 在 KMP 下按目标生成配置。本项目只有 android 一个目标，
    // 所以挂 kspAndroid 就够；加 iOS/桌面目标时，每个目标都要各挂一次。
    add("kspAndroid", libs.androidx.room.compiler)
}

// 引导页的 Lottie 动画与字标图走 Compose Resources（files/lottie/*.json、drawable/wordmark_*）。
compose.resources {
    publicResClass = true
    packageOfResClass = "com.nzd.antigravitypanel.resources"
    generateResClass = always
}

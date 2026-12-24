package com.nzd.antigravitypanel

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.nzd.antigravitypanel.data.store.primeKeyValueStore
import com.nzd.antigravitypanel.ui.theme.resolveDarkTheme

class MainActivity : ComponentActivity() {
    /** 首帧组合完成后由 SideEffect 置位；keepOnScreen 的内容条件 */
    private var contentReady = false
    private var splashStartedAt = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        // 必须在 super.onCreate 之前装：把启动主题（Theme.AntigravityPanel.Starting）
        // 切回 postSplashScreenTheme，并把启动窗口的动画图标接管给系统播放。
        val splashScreen = installSplashScreen()
        splashStartedAt = SystemClock.uptimeMillis()
        super.onCreate(savedInstanceState)
        // 开屏动画（drawable/ic_launcher_splash，AVD）总长 500 ms（对齐 KernelSU）：
        // 四条柱子从左到右依次长出，随后六颗星芒边旋转边淡入。两个条件“或”起来：
        //   1) 内容还没组合好 → 不撤启动窗口（冷启动慢时兜底）；
        //   2) 还没满 500 ms → 不撤，否则动画会被截在半路。
        // 返回 true 时底层只是挡住第一帧绘制（v31+ 是 android.R.id.content 的 onPreDraw），
        // 所以组合照常进行，SideEffect 照常执行，不会卡死。
        splashScreen.setKeepOnScreenCondition {
            !contentReady || SystemClock.uptimeMillis() - splashStartedAt < SplashAnimationDurationMs
        }

        // 数据库路径和加密存储都要 Context，任何界面出现之前就得备好
        initPlatform(applicationContext)
        // 加密存储预热处理：概览的状态卡要在**第一帧**就显示上次缓存的凭证状态，
        // 等不了 suspend 读取。这一下要读磁盘，趁启动画面还盖着的时候付掉。
        primeKeyValueStore()

        setContent {
            var colorMode by remember { mutableIntStateOf(com.nzd.antigravitypanel.ui.theme.ColorMode.SYSTEM) }
            val darkMode = resolveDarkTheme(colorMode, isSystemInDarkTheme())

            DisposableEffect(darkMode) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { darkMode },
                    navigationBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { darkMode },
                )
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    // 小米机型上不关掉会导致导航栏出现强制对比度底色
                    window.isNavigationBarContrastEnforced = false
                }
                onDispose {}
            }

            App(onColorModeChange = { colorMode = it })
            // 首帧组合已提交 → 放开 keepOnScreen 的内容条件（另一条是 500 ms 动画时长）
            SideEffect { contentReady = true }
        }
    }

    private companion object {
        /** 与 themes.xml 的 windowSplashScreenAnimationDuration、AVD 总时长三处一致 */
        const val SplashAnimationDurationMs = 500L
    }
}

package com.nzd.antigravitypanel.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.painter.Painter

/**
 * 关于页要用到的两张图：应用图标与开发者头像。
 *
 * 走 expect/actual 而不是 composeResources：这两张图**只有 Android 端需要**，
 * 而 composeResources 会为每个目标都打包一份资源、还要生成一整套访问器。
 * 目前工程只有 android 一个目标，放进 androidMain 的 res 最省事。
 *
 * 资源本体：
 * - `shared/src/androidMain/res/drawable/ic_app.xml`（与启动图标同一个矢量）
 * - `shared/src/androidMain/res/drawable/ic_app_mark.xml`（只有字形，没有白底板）
 * - `shared/src/androidMain/res/drawable/dev_avatar.png`
 */
@Composable
expect fun appIconPainter(): Painter

/**
 * 关于页顶部的 logo mark。HyperIsland 的 `about_logo_mark` 是一张**纯遮罩**图：
 * 图里只有形状没有颜色，颜色是运行期用渐变刷上去的（见 `AboutScreen` 的
 * `colorfulMask` / `textureBlur`）。所以这里的矢量也只留字形、去掉了白底板——
 * 留着底板的话，整块会被刷成一块实心渐变，字形反而看不见。
 */
@Composable
expect fun appMarkPainter(): Painter

@Composable
expect fun developerAvatarPainter(): Painter

/**
 * 概览状态卡右下角那个大号状态符号。
 *
 * 抄的是 HyperIsland 概览页的做法：一张 110dp 的图标压在卡片右下角、被裁掉一角，
 * 用状态色 + 78% 透明度画。所以这里只要形状，颜色由调用方 tint。
 */
enum class StatusGlyph {
    /** 圆环 + 打勾：已识别、已导入 json 这类"能正常用"的状态。 */
    CHECK,

    /** 圆环 + 感叹号：未输入、过期这类需要处理的状态。 */
    ALERT,
}

/** 资源：`shared/src/androidMain/res/drawable/ic_status_check.xml` / `ic_status_alert.xml`。 */
@Composable
expect fun statusGlyphPainter(glyph: StatusGlyph): Painter

/**
 * 每日首胜宝箱的箱子插画，用在概览页那个弹窗的左侧。
 *
 * 素材抄官方 PC 端的 `first_win_chest.webp`（1024×1024、带 alpha），原样放进
 * `shared/src/androidMain/res/drawable-nodpi/`：它是一张**已经带高光和阴影的成品插画**，
 * 不像上面的状态符号那样需要 tint，所以拿到之后直接 `Image` 画出来，谁都别给它上色。
 *
 * 目前只有概览页那个弹窗用。别顺手拿它去顶掉顶栏那颗图标按钮 —— 顶栏要的是随主题
 * 变色的单色矢量，这里是张彩色插画，混着用在浅色主题下会是一坨看不清的东西。
 */
@Composable
expect fun firstWinChestPainter(): Painter

/**
 * 周报「本周收获」那颗钛金宝箱图标。
 *
 * 和 [firstWinChestPainter] 不是同一张图：那张是首胜宝箱弹窗用的，颜色偏暗；
 * 周报这张是用户指定的 `bx.png`（蓝紫色科幻箱子，带透明底）。
 */
@Composable
expect fun weeklyChestPainter(): Painter

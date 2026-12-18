package com.nzd.antigravitypanel.ui.signin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nzd.antigravitypanel.ui.component.GlassMenuButton
import com.nzd.antigravitypanel.ui.component.LocalPageBackdrop
import com.nzd.antigravitypanel.ui.component.imageVector
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * QQ 周签到弹层右上角那颗「更多」的玻璃菜单。
 *
 * 三件事都指向同一个前置动作：**去抓一次带 uin / p_skey 的请求**。
 * 所以这里放的不是"设置"，而是两条直达现场的路（Reqable 抓包页、游戏中心礼包页）
 * 和一条改路标的入口。这两条链接本身不写死：Reqable 没有公开 scheme、游戏中心各版本
 * 的入口页也在变，真要一键跳过去只能借 ShortX 那类自动化壳，
 * 具体 Uri 只能由用户填（`shortx://run?id=DA-…`）。
 *
 * 0.9.5：由 [GlassMenuButton] 自带触发按钮、锚点与根宿主弹层（收起缩回按钮位置）。
 */
@Composable
internal fun QqDeepLinkMenu(
    onOpenReqable: () -> Unit,
    onOpenGameCenter: () -> Unit,
    onConfigure: () -> Unit,
) {
    GlassMenuButton(
        icon = MiuixIcons.Symbol.More.imageVector,
        contentDescription = "更多",
        tint = MiuixTheme.colorScheme.onSurface,
        // 这颗「更多」只在弹层标题栏里、下面没有可下滑的页面：不铺玻璃圆底
        showBackground = false,
    ) { dismiss ->
        GlassPopupItem(
            text = "打开 Reqable",
            onClick = {
                onOpenReqable()
                dismiss()
            },
        )
        GlassPopupItem(
            text = "打开 QQ游戏中心",
            onClick = {
                onOpenGameCenter()
                dismiss()
            },
        )
        GlassPopupItem(
            text = "设定深度链接 Uri",
            onClick = {
                onConfigure()
                dismiss()
            },
        )
    }
}

/**
 * 「设定深度链接 Uri」的弹窗。
 *
 * 两个输入框 + 一个「确定」，没有分步：这两条 Uri 是同一种东西，
 * 拆成两个弹窗只会让人以为它们各管各的。
 *
 * ⚠️ 用 [WindowDialog]（平台 Dialog 窗口）而不是 Miuix 的合成层对话框：
 * 它是在**签到弹层开着的时候**弹出来的，平台窗口天然在弹层之上；
 * 合成层那套按 zIndex 排，弹层的 z-index 是后分配的，容易被压在底下。
 *
 * 由调用方按 `if (show)` 条件组合，所以这里的输入框状态每次打开都是新初始化的 ——
 * 不用再写一个 `LaunchedEffect(show)` 去回填。
 */
@Composable
internal fun QqDeepLinkDialog(
    reqableLink: String,
    gameCenterLink: String,
    onDismiss: () -> Unit,
    onSave: (String, String) -> Unit,
) {
    val reqable = rememberTextFieldState(initialText = reqableLink)
    val gameCenter = rememberTextFieldState(initialText = gameCenterLink)

    GlassDialog(
        backdrop = LocalPageBackdrop.current,
        show = true,
        title = "设定深度链接 Uri",
        onDismissRequest = onDismiss,
    ) {
        Column {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                GlassTextField(
                    state = reqable,
                    label = "打开 Reqable",
                    modifier = Modifier.fillMaxWidth(),
                    lineLimits = TextFieldLineLimits.SingleLine,
                )
                GlassTextField(
                    state = gameCenter,
                    label = "打开 QQ游戏中心",
                    modifier = Modifier.fillMaxWidth(),
                    lineLimits = TextFieldLineLimits.SingleLine,
                )
            }
            Row(modifier = Modifier.padding(top = 16.dp)) {
                GlassDialogButton(
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Normal,
                    onClick = onDismiss,
                ) {
                    Text("取消")
                }
                Spacer(modifier = Modifier.width(12.dp))
                GlassDialogButton(
                    modifier = Modifier.weight(1f),
                    // 蓝底白字（主题色），和另两块签到弹层的「确定」同一套
                    role = GlassDialogButtonRole.Primary,
                    onClick = {
                        onSave(reqable.text.toString(), gameCenter.text.toString())
                    },
                ) {
                    Text("确定")
                }
            }
        }
    }
}

package com.nzd.antigravitypanel.ui.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nzd.antigravitypanel.ui.component.LocalPageBackdrop
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 引导「账号登录 → 手动输入 Cookie」弹出的 Glass 对话框。
 *
 * 版式跟设置页里那几个确认弹窗同一套（[GlassDialog] + [GlassDialogButton]）：
 * 说明一行 → 多行 Cookie 输入框 → 错误提示（有才显示）→ 底部「取消 / 确定」。
 *
 * @param saving 保存中：按钮置灰、输入框禁用，避免连点提交两次
 * @param error 保存失败的原因（解析失败 / 格式不对），显示在输入框下方
 * @param onSubmit 点「确定」，传进去的是去掉首尾空白后的 Cookie 原文
 */
@Composable
fun OnboardingCookieDialog(
    show: Boolean,
    saving: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSubmit: (String) -> Unit,
) {
    val cookieState = rememberTextFieldState()
    val input = cookieState.text.toString().trim()

    // 每次重新打开都是干净的输入框；保存失败时不关弹窗，已输入内容保留。
    LaunchedEffect(show) {
        if (show) cookieState.edit { replace(0, length, "") }
    }

    GlassDialog(
        backdrop = LocalPageBackdrop.current,
        show = show,
        title = "手动输入 Cookie",
        onDismissRequest = { if (!saving) onDismiss() },
    ) {
        Column {
            Text(
                text = "请粘贴包含 openid、acctype、appid、access_token 等字段的完整 Cookie 原文。",
                fontSize = 13.sp,
                lineHeight = 19.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Spacer(Modifier.height(12.dp))
            GlassTextField(
                state = cookieState,
                label = "Cookie",
                modifier = Modifier.fillMaxWidth(),
                enabled = !saving,
                lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 5),
            )
            if (error != null) {
                Spacer(Modifier.height(10.dp))
                Text(
                    text = error,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = MiuixTheme.colorScheme.error,
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                GlassDialogButton(
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Normal,
                    enabled = !saving,
                    onClick = onDismiss,
                ) {
                    Text("取消")
                }
                GlassDialogButton(
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Primary,
                    enabled = input.isNotBlank() && !saving,
                    onClick = { if (input.isNotBlank()) onSubmit(input) },
                ) {
                    Text("确定")
                }
            }
        }
    }
}

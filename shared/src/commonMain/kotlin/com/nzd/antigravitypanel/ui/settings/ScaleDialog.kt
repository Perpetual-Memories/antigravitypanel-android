package com.nzd.antigravitypanel.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nzd.antigravitypanel.ui.component.LocalPageBackdrop
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme

/** 只允许输入数字（同 KernelSU 的 `ScaleInputTransformation`）。 */
private val ScaleInputTransformation = InputTransformation {
    if (!asCharSequence().all(Char::isDigit)) revertAllChanges()
}

/**
 * 「界面缩放」的数值输入弹窗，照 KernelSU 的 `ScaleDialog`。
 * 输入 80–110（百分比），越界钳回范围后再写设置。
 */
@Composable
internal fun ScaleDialog(
    show: Boolean,
    onDismissRequest: () -> Unit,
    volumeState: () -> Float,
    onVolumeChange: (Float) -> Unit,
) {
    GlassDialog(
        backdrop = LocalPageBackdrop.current,
        show = show,
        title = "界面缩放",
        summary = "80% - 110%",
        onDismissRequest = onDismissRequest,
        content = {
            val field = remember(show) { TextFieldState((volumeState() * 100).toInt().toString()) }
            GlassTextField(
                modifier = Modifier.padding(bottom = 16.dp),
                state = field,
                lineLimits = TextFieldLineLimits.SingleLine,
                inputTransformation = ScaleInputTransformation,
                trailingIcon = {
                    Text(
                        text = "%",
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = colorScheme.onSurfaceVariantActions,
                    )
                },
            )
            Row(horizontalArrangement = Arrangement.SpaceBetween) {
                GlassDialogButton(
                    onClick = onDismissRequest,
                    modifier = Modifier.weight(1f),
                ) {
                    Text("取消", style = MiuixTheme.textStyles.button)
                }
                Spacer(Modifier.width(20.dp))
                GlassDialogButton(
                    onClick = {
                        val parsed = field.text.toString().toIntOrNull()
                        val clamped = parsed?.coerceIn(80, 110) ?: (volumeState() * 100).toInt()
                        onVolumeChange(clamped / 100f)
                        onDismissRequest()
                    },
                    modifier = Modifier.weight(1f),
                    role = GlassDialogButtonRole.Primary,
                ) {
                    Text("确定", style = MiuixTheme.textStyles.button)
                }
            }
        },
    )
}

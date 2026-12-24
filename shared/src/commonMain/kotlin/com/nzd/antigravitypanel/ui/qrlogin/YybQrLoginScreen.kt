package com.nzd.antigravitypanel.ui.qrlogin

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nzd.antigravitypanel.data.yyb.YYB_LOGIN_TITLE
import com.nzd.antigravitypanel.data.yyb.YybLoginStage
import com.nzd.antigravitypanel.data.yyb.YybLoginUiState
import com.nzd.antigravitypanel.data.yyb.formatYybCountdown
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Timer
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.nzd.antigravitypanel.ui.component.imageVector

private val YYB_QR_CARD_SIZE = 248.dp

/**
 * 微信扫码登录（应用宝 PC 渠道）：本机出示微信授权二维码，不使用本机相机。
 *
 * 交互对齐 PC 端反重力数据面板 2.0.3 登录页：
 * - 二维码 120s 有效，倒计时胶囊「timer 图标 + m:ss 后失效」；
 * - 「换一张」胶囊（refresh 图标）45s 冷却，冷却中禁用并显示「Ns 后可换」；
 * - 二维码失效时压暗并提示「二维码已失效」，不再因长轮询网络中断弹红字。
 */
@Composable
fun YybQrLoginScreen(
    state: YybLoginUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MiuixTheme.colorScheme.surface)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = MiuixIcons.Symbol.Back.imageVector,
                    contentDescription = "返回",
                    tint = MiuixTheme.colorScheme.onBackground,
                    modifier = Modifier.size(22.dp),
                )
            }
            Text(
                text = YYB_LOGIN_TITLE,
                modifier = Modifier.weight(1f).padding(end = 12.dp),
                color = MiuixTheme.colorScheme.onBackground,
                fontSize = 15.sp,
                lineHeight = 20.sp,
                fontWeight = FontWeight.Medium,
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            val qr = state.qr
            val qrVisible = qr != null && state.stage in setOf(
                YybLoginStage.WAITING_SCAN,
                YybLoginStage.SCANNED,
                YybLoginStage.AUTHORIZING,
                YybLoginStage.EXCHANGING,
                YybLoginStage.SUCCESS,
                YybLoginStage.EXPIRED,
                YybLoginStage.CANCELLED,
            )
            if (qrVisible && qr != null) {
                val dimmed = state.stage == YybLoginStage.EXPIRED || state.stage == YybLoginStage.CANCELLED
                Box(
                    modifier = Modifier
                        .size(YYB_QR_CARD_SIZE)
                        .alpha(if (dimmed) 0.28f else 1f)
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color.White)
                        .padding(16.dp),
                ) {
                    YybQrImage(
                        imageBytes = qr.imageBytes,
                        modifier = Modifier.fillMaxSize(),
                    )
                }
                Spacer(modifier = Modifier.height(28.dp))
            }

            Text(
                text = when (state.stage) {
                    YybLoginStage.LOADING_QR -> "正在获取微信二维码…"
                    YybLoginStage.WAITING_SCAN -> "使用另一台设备的微信扫描二维码"
                    YybLoginStage.SCANNED -> "已扫描，请在微信中确认授权"
                    YybLoginStage.AUTHORIZING -> "正在建立应用宝授权会话…"
                    YybLoginStage.EXCHANGING -> "正在获取登录凭证…"
                    YybLoginStage.SUCCESS -> "登录成功"
                    YybLoginStage.EXPIRED -> "二维码已失效"
                    YybLoginStage.CANCELLED -> "已取消扫码登录"
                    YybLoginStage.FAILED -> state.error ?: "登录失败，请重试"
                    YybLoginStage.IDLE -> "正在准备…"
                },
                color = if (state.stage == YybLoginStage.FAILED) {
                    MiuixTheme.colorScheme.error
                } else {
                    MiuixTheme.colorScheme.onBackground
                },
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "授权仅用于本次登录，请勿把二维码截图或转发给他人。\n请勿在短时间内反复取码或重复登录，频繁登录会触发微信风控（403）。",
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
            )

            if (state.stage in setOf(
                    YybLoginStage.WAITING_SCAN,
                    YybLoginStage.SCANNED,
                    YybLoginStage.AUTHORIZING,
                    YybLoginStage.EXCHANGING,
                    YybLoginStage.EXPIRED,
                    YybLoginStage.CANCELLED,
                    YybLoginStage.FAILED,
                )
            ) {
                Spacer(modifier = Modifier.height(22.dp))
                YybQrFooter(state = state, onRefresh = onRefresh)
            }
        }
    }
}

/** 底部两枚胶囊：二维码倒计时（timer）与「换一张」（refresh，带 45s 冷却）。 */
@Composable
private fun YybQrFooter(
    state: YybLoginUiState,
    onRefresh: () -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (state.stage == YybLoginStage.WAITING_SCAN || state.stage == YybLoginStage.SCANNED) {
            YybCapsule(
                text = "${formatYybCountdown(state.secondsLeft)} 后失效",
                icon = MiuixIcons.Symbol.Timer.imageVector,
                contentColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        val canRefresh = state.canRefresh
        val refreshLabel = if (!canRefresh && state.cooldownSecondsLeft > 0) {
            "${state.cooldownSecondsLeft}s 后可换"
        } else {
            "换一张"
        }
        YybCapsule(
            text = refreshLabel,
            icon = MiuixIcons.Symbol.Refresh.imageVector,
            contentColor = if (canRefresh) {
                MiuixTheme.colorScheme.primary
            } else {
                MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.45f)
            },
            onClick = if (canRefresh) onRefresh else null,
        )
    }
}

@Composable
private fun YybCapsule(
    text: String,
    icon: ImageVector,
    contentColor: Color,
    onClick: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(percent = 50)
    Row(
        modifier = Modifier
            .clip(shape)
            .background(MiuixTheme.colorScheme.surfaceContainer)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = contentColor,
            modifier = Modifier.size(16.dp),
        )
        Text(
            text = text,
            color = contentColor,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

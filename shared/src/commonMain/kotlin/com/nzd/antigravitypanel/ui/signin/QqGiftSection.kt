package com.nzd.antigravitypanel.ui.signin

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nzd.antigravitypanel.data.qq.QqWeeklySignIn
import com.nzd.antigravitypanel.ui.component.InfoGrid
import com.nzd.antigravitypanel.ui.component.openUrl
import com.nzd.antigravitypanel.ui.component.showToast
import com.nzd.antigravitypanel.ui.settings.SettingsItemMargin
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType
import com.nzd.antigravitypanel.ui.component.imageVector

/**
 * 签到页里「QQ游戏中心周签到礼包」那一块。
 *
 * 和上面的小程序每日签到并列，但**是另一套凭证**：要用户单独粘一段 QQ 登录 cookie
 * （`uin` / `p_skey` 那串）。没粘之前整块是引导，不是错误。
 *
 * 凭证和「自动领取」开关**收进了弹层**（[CredentialSheet]）：天天要看的只有
 * "今天领没领"和几个数字，输入框和警告摊在页面上会把它们挤到角落。
 * 轻触这张卡片呼出弹层——卡片本身不跳转，只是个开关。
 *
 * 领取结果**不再在这一页弹**：四块签到的结果统一由概览页那层 Snackbar 说
 * （见 `SignInCelebration`），免得每次进这页都被一个"好的"挡住。
 */
@Composable
fun QqGiftSection(
    status: QqWeeklySignIn,
    bound: Boolean,
    available: Boolean,
    loading: Boolean,
    claiming: Boolean,
    error: String?,
    /** 已保存的凭证原文，弹层里回显用。 */
    credentialRaw: String,
    autoClaim: Boolean,
    onClaim: () -> Unit,
    onSaveCredential: (String) -> Unit,
    onAutoClaimChange: (Boolean) -> Unit,
    onClearCredential: () -> Unit,
    /** 导入抓包文件（HAR）自动识别 QQ 凭证。 */
    onImportHar: (String) -> Unit,
    /** 弹层「更多」→「打开 Reqable」要启动的深度链接。空串 = 还没设过。 */
    deepLinkReqable: String = "",
    /** 同上，「打开 QQ游戏中心」那条。 */
    deepLinkGameCenter: String = "",
    /** 保存两条深度链接（设备级，不跟账号走）。 */
    onSaveDeepLinks: (String, String) -> Unit = { _, _ -> },
) {
    var sheet by remember { mutableStateOf(false) }
    var deepLinkDialog by remember { mutableStateOf(false) }

    SmallTitle(text = "QQ游戏中心周签到礼包")
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainer),
        pressFeedbackType = PressFeedbackType.Sink,
        onClick = { sheet = true },
    ) {
        // 未绑定时整块交给 BasicComponent 自己管留白，外面不再垫 16dp——
        // 垫了会变成 16+18 双层留白，比已绑定时的文字还往里缩一截
        Column(modifier = if (bound) Modifier.padding(16.dp) else Modifier) {
            if (!bound) {
                // 说明文字走 BasicComponent（**不传 onClick**：它不是可点条目），
                // 留白用标准的 insideMargin，和弹层里那块、设置页条目一份。
                // 外面这张 Card 就是"套在外面的 Card"，所以这里不再垫一层 16dp——
                // 垫了会变成 16+18 双层留白，文字比已绑定时那块还往里缩。
                BasicComponent(insideMargin = SettingsItemMargin) {
                    Text(
                        // 必须点名"和小程序的 Cookie 不通用"：这是最常被问的一句，
                        // 用户手上已经有一段抓好的 Cookie，直接粘进来会一直绑不上
                        text = "轻触卡片填写登录凭证，和逆战未来工具箱小程序Cookie不通用，请自行抓取。",
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                Button(
                    modifier = Modifier
                        .padding(start = 16.dp, top = 14.dp, end = 16.dp, bottom = 16.dp)
                        .fillMaxWidth(),
                    onClick = { sheet = true },
                ) {
                    Text("填入 QQ 登录凭证")
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = when {
                            loading && !available -> "同步中…"
                            !available -> "还没拿到状态"
                            // 缓存跨天了：周签到是按周走的，隔天的旧数字不能当今天的结论，
                            // 否则会出现"都星期六了还显示星期五已签到"
                            status.stale -> "还没拿到今天的状态"
                            status.canClaim -> "今天可以领"
                            // 领完 canGot 就翻成 false。除了"今天领过了"，
                            // 理论上也可能是活动停了，但官方这个入口常年挂着，
                            // 99% 的情况就是领过了——说"今天不能领"反而让人反复点。
                            else -> "已领取"
                        },
                        modifier = Modifier.weight(1f),
                        // 字号字重和上面「今天已签到」那行一致：三块是并列的，
                        // 领完了就是"今天这件事办完了"，视觉权重也该一样
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (available && !status.canClaim) {
                            signInAccentColor()
                        } else {
                            MiuixTheme.colorScheme.onSurface
                        },
                    )
                    if (claiming) {
                        CircularProgressIndicator(
                            progress = null,
                            size = 22.dp,
                            strokeWidth = 3.dp,
                            colors = ProgressIndicatorDefaults.progressIndicatorColors(
                                foregroundColor = MiuixTheme.colorScheme.primary,
                                backgroundColor = MiuixTheme.colorScheme.surfaceVariant,
                            ),
                        )
                    }
                }

                if (available) {
                    // 版式和小程序那块一致：两列指标，左边进度、右边奖励。
                    // 不列整周的奖励清单——概览不是礼包列表，七天各发什么点开官方看更准。
                    //
                    // 「连续签到」取 weekDay 而不是 day：day 会走到 8，但那不是一周里的
                    // 第 8 天，是七天全签满之后的额外奖励，显示成「8 天」是错的。
                    //
                    // 本周签满之后服务端通常不再给 nextSignProps，这时下一格就是满签奖励。
                    val next = status.nextReward.ifBlank {
                        status.fullWeekBonus.takeIf { status.weekDay >= status.totalDays }.orEmpty()
                    }
                    InfoGrid(
                        items = buildList {
                            add("连续签到" to "${status.weekDay} 天")
                            add("本周" to "${status.weekDay}/${status.totalDays}")
                            add("今日奖励" to status.todayReward.ifBlank { "—" })
                            add("明日奖励" to next.ifBlank { "—" })
                        },
                        modifier = Modifier.padding(top = 14.dp),
                    )
                }

                if (available && status.canClaim) {
                    Button(
                        modifier = Modifier
                            .padding(top = 14.dp)
                            .fillMaxWidth(),
                        onClick = onClaim,
                        enabled = !claiming,
                    ) {
                        Text("领取周签到礼包")
                    }
                }

                if (error != null) {
                    Text(
                        text = error,
                        modifier = Modifier.padding(top = 12.dp),
                        fontSize = 14.sp,
                        color = MiuixTheme.colorScheme.error,
                    )
                }
            }
        }
    }

    CredentialSheet(
        show = sheet,
        title = "QQ游戏中心周签到礼包",
        hint = "在 QQ 里进游戏中心的礼包页抓一次请求，把 Cookie 请求头整条粘进来。" +
            "里面要有 uin 和 p_skey。凭证只保存在本机（加密），不会上传到任何服务器；" +
            "重新登录 QQ 后会失效，那时得重新抓一次。",
        inputLabel = "QQ Cookie",
        savedRaw = credentialRaw,
        bound = bound,
        autoClaim = autoClaim,
        autoClaimSummary = if (autoClaim) {
            "打开 app 时顺手领一次，每天最多一次"
        } else {
            "默认关着：那个接口是批量领取，会把服务端认为能领的礼包一起领掉"
        },
        error = error,
        onSave = onSaveCredential,
        onAutoClaimChange = onAutoClaimChange,
        onClear = onClearCredential,
        onImportHar = onImportHar,
        onDismiss = { sheet = false },
        // 右上角那颗「更多」：两条直达现场的路 + 一条改路标的入口。
        // 0.9.5：GlassMenuButton 自带锚点与根宿主弹层，不再需要外层 Box 当锚。
        endAction = {
            QqDeepLinkMenu(
                onOpenReqable = { openDeepLink(deepLinkReqable, "Reqable") },
                onOpenGameCenter = { openDeepLink(deepLinkGameCenter, "QQ游戏中心") },
                onConfigure = { deepLinkDialog = true },
            )
        },
    )

    // 平台窗口对话框，天然盖在签到弹层之上（见 QqDeepLinkDialog 的注释）
    if (deepLinkDialog) {
        QqDeepLinkDialog(
            reqableLink = deepLinkReqable,
            gameCenterLink = deepLinkGameCenter,
            onDismiss = { deepLinkDialog = false },
            onSave = { reqable, gameCenter ->
                deepLinkDialog = false
                onSaveDeepLinks(reqable, gameCenter)
            },
        )
    }
}

/**
 * 启动用户自己填的深度链接。
 *
 * 两种失败要分开说，因为该做的事不一样：
 * - 没填过：去「设定深度链接 Uri」，别让人对着一个不动的按钮猜；
 * - 填了但拉不起来：scheme 写错了 / 对应 App 没装，系统那侧直接抛异常。
 */
private fun openDeepLink(uri: String, appName: String) {
    if (uri.isBlank()) {
        showToast("还没有设定「$appName」的深度链接，先点「设定深度链接 Uri」")
        return
    }
    if (!openUrl(uri)) {
        showToast("没有应用能打开这条 Uri，检查一下「$appName」的设定")
    }
}

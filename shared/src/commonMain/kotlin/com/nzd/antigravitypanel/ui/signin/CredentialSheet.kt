package com.nzd.antigravitypanel.ui.signin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nzd.antigravitypanel.ui.component.CardCornerRadius
import com.nzd.antigravitypanel.ui.component.rememberTextFilePicker
import com.nzd.antigravitypanel.ui.settings.SettingsItemMargin
import com.nzd.antigravitypanel.ui.theme.isInDarkTheme
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Import
import top.yukonga.miuix.kmp.icon.symbol.Ok
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.nzd.antigravitypanel.ui.component.imageVector
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import com.nzd.antigravitypanel.ui.component.LocalPageBackdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassCard
import top.yukonga.miuix.kmp.glass.GlassCardDefaults

/** 那句风险提示。三块签到共用一套文案，改一处即可。 */
internal const val SIGNIN_RISK_NOTICE =
    "使用APP手动或自动签到不排除封号或账号被标记的可能，风险请自行考量承担，" +
        "APP不对您账号造成的任何损失负责"

/**
 * 底部「导入抓包 / 清除凭证」两颗按钮的统一定高。
 *
 * **不能拿 Miuix 的 `ButtonDefaults.MinHeight`（40dp）当行高**：那是**下限**，不是实际高度，
 * 按钮真实高度是「内容 + insideMargin」，比 40 高。拿 40 去顶 height() 会把一行字上下裁掉。
 * 52 的内容区有 28dp，一行字怎么都放得下。
 */
internal val ACTION_BUTTON_HEIGHT = 52.dp


/**
 * 轻触签到卡片呼出的「cookie 设定」。QQ 游戏中心周签到和心悦悦享卡共用一份。
 *
 * 之所以收进弹层而不是摊在页面上：**凭证和"自动领取"是配置，不是每天要看的信息**。
 * 摊开的话一屏里一半是输入框和警告，真正要看的"今天领没领"被挤到角落；
 * 收进弹层后卡片上只留状态和数字，配置按需取用。
 *
 * 版式照「账号详细信息」那个弹层（`AccountDetailSheet`）：
 * 纵向 14dp 间距、只补底部间距（`OverlayBottomSheet` 已经套了横向 insideMargin）。
 *
 * 保存按钮在**输入框内部最右侧**（照 HyperIsland 的 AI 通知摘要页里 API Key / 模型
 * 那两个 `TextField` 的 `trailingIcon`）：输入框和它的操作应该是一体的，
 * 摊在下面做一条通栏按钮会把"填"和"存"拆成两步，还白占一行。
 *
 * @param hint 顶部提示文字。套在 Card 里，**不是可点条目**。
 * @param savedRaw 已保存的凭证原文，用于回显。跟着它走：清除凭证后输入框会顺势清空。
 */
@Composable
fun CredentialSheet(
    show: Boolean,
    /** 弹层标题（QQ 周签到 / 悦享卡各用自己那块的名字，不再统一叫「Cookie 设定」）。 */
    title: String,
    hint: String,
    inputLabel: String,
    savedRaw: String,
    bound: Boolean,
    autoClaim: Boolean,
    autoClaimSummary: String,
    error: String?,
    onSave: (String) -> Unit,
    onAutoClaimChange: (Boolean) -> Unit,
    onClear: () -> Unit,
    /** 导入抓包文件。拿到的是文件内容（UTF-8 文本），由 ViewModel 去认凭证。 */
    onImportHar: (String) -> Unit,
    onDismiss: () -> Unit,
    /**
     * 标题栏右侧那颗按钮。
     *
     * 只有 QQ 周签到用它（「更多」→ 打开 Reqable / 游戏中心 / 设定深度链接），
     * 心悦那块传 null 就什么都不摆。做成槽位而不是在这里写死菜单：这块弹层
     * 是两块签到共用的，把 QQ 专有的动作塞进来会让另一块平白多一颗按钮。
     */
    endAction: (@Composable () -> Unit)? = null,
) {
    val state = rememberTextFieldState()
    var confirmClear by remember { mutableStateOf(false) }
    val pickHar = rememberTextFilePicker { text ->
        if (text != null) onImportHar(text)
    }

    // 只跟着已保存的原文走：清除凭证后 savedRaw 变空，这里顺势把输入框清掉。
    // 条件判断不能省——无脑赋值会把用户正在输入的内容冲掉。
    LaunchedEffect(show, savedRaw) {
        if (state.text.toString() != savedRaw) {
            state.edit { replace(0, length, savedRaw) }
        }
    }

    GlassBottomSheet(
        backdrop = LocalPageBackdrop.current,
        show = show,
        title = title,
        endAction = endAction,
        onDismissRequest = onDismiss,
    ) { _ ->
        // 外层只负责"滚动区 + 固定底栏"，自身不滚。
        // 滚动区高度 = 弹层可用高度 - 底栏，保证底栏永远在屏幕里（小屏 / 键盘弹起也成立）。
        // 让出系统导航栏（手势条）+ 12dp：弹层贴底，不让 inset 的话底栏会被手势条压住
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
        ) {
        val contentMax = (maxHeight - ACTION_BUTTON_HEIGHT).coerceAtLeast(200.dp)
        Column(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = contentMax)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            HintCard(text = hint)

            val input = state.text.toString()
            GlassTextField(
                state = state,
                label = inputLabel,
                modifier = Modifier.fillMaxWidth(),
                lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 5),
                // 保存做成输入框内的尾图标：照 HyperIsland 的 AI 通知摘要那两个输入框。
                // 点它就存——没有"保存成功"之外的话要说，失败由下面那行红字负责。
                trailingIcon = {
                    IconButton(
                        onClick = { if (input.isNotBlank()) onSave(input) },
                        enabled = input.isNotBlank(),
                    ) {
                        Icon(
                            imageVector = MiuixIcons.Symbol.Ok.imageVector,
                            contentDescription = "保存凭证",
                            tint = MiuixTheme.colorScheme.onSurface,
                        )
                    }
                },
            )

            // 已经存过就不用再谎报一次；"已保存"这三个字得跟着**当前保存值**走，
            // 用户在输入框里改着的时候不该显示。
            if (bound && error == null && input == savedRaw) {
                Text(
                    text = "已保存到本机",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }

            if (error != null) {
                ErrorNotice(text = error)
            }

            RiskNotice()

            GlassCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 16.dp,
            ) {
                SwitchPreference(
                    checked = autoClaim,
                    onCheckedChange = onAutoClaimChange,
                    title = "打开APP自动签到",
                    summary = autoClaimSummary,
                    insideMargin = SettingsItemMargin,
                )
            }

        }

        // 「导入抓包」和「清除凭证」并排，**固定在弹层底部、不跟着内容滚**：
        // 左边那颗是方形的（宽高接近 1:1），蓝色底白色 Import 图标；
        // 右边那条按剩余宽度铺满。没填过凭证时右边变灰禁用 ——
        // 位置要一直在（用户得知道"这里能清"），只是点不动。
        Row(
                modifier = Modifier
                    .fillMaxWidth()
                    // 行高写死，方形那颗才有确定的解：fillMaxHeight 拿到 52，
                    // aspectRatio 在"宽不限、高封顶"的约束下必然取 52×52。
                    // 反过来用 IntrinsicSize.Max 让按钮自己撑高是不行的——
                    // 竖向滚动里高度没有上界，aspectRatio 会解出一个占满整行宽度的巨型方块。
                    .height(ACTION_BUTTON_HEIGHT),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Button(
                    // 尺寸参数都要显式给：默认的 minWidth（58dp）会把方形撑成长条，
                    // insideMargin（16×13）留着的话图标周围会多出一圈、比例又不方了。
                    // minHeight 清成 0，高度完全交给 fillMaxHeight（= 行高）。
                    modifier = Modifier
                        .fillMaxHeight()
                        .aspectRatio(1f),
                    minWidth = 0.dp,
                    minHeight = 0.dp,
                    insideMargin = PaddingValues(0.dp),
                    colors = ButtonDefaults.buttonColors(
                        color = MiuixTheme.colorScheme.primary,
                        contentColor = Color.White,
                    ),
                    onClick = { pickHar() },
                ) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Import.imageVector,
                        contentDescription = "从抓包文件导入",
                        // 显式给尺寸：方形按钮不大，图标按默认尺寸画会顶到边上
                        modifier = Modifier.size(22.dp),
                        tint = Color.White,
                    )
                }

                // 清除凭证**一直在**：没填过时置灰禁用（用户得知道这里有这个口子），
                // 填过之后才是红底白字。清掉不可恢复，所以点了先弹一次确认。
                //
                // minHeight 必须清成 0：默认 40dp 会顶住 height(52)，
                // 但 40 本身装不下一行字（内容区只剩 14dp），四个字被上下裁掉。
                // insideMargin 纵向压到 12，内容区 28dp，怎么换字号都放得下。
                Button(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    minHeight = 0.dp,
                    insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                    enabled = bound,
                    colors = ButtonDefaults.buttonColors(
                        color = MiuixTheme.colorScheme.error,
                        disabledColor = MiuixTheme.colorScheme.disabledSecondaryVariant,
                        contentColor = Color.White,
                        disabledContentColor = MiuixTheme.colorScheme.disabledOnSecondaryVariant,
                    ),
                    onClick = { if (bound) confirmClear = true },
                ) {
                    Text("清除凭证")
                }
            }
        }
        }
    }

    ClearCredentialDialog(
        show = confirmClear,
        onDismiss = { confirmClear = false },
        onConfirm = {
            confirmClear = false
            onClear()
        },
    )
}

/**
 * 说明文字块。样式照 **HyperIsland「AI 通知摘要」页最底下那张 `ai_tips` 卡**：
 * 副色底 + `body2` 字号的灰色说明，横向 18dp、纵向 16dp。
 *
 * 之所以是副色底而不是普通卡片色：这块是"该怎么用"的说明，不是数据，
 * 和周围的灰卡片拉开一点色差，眼睛才会把它当成另一类东西。
 * **注意别用这套配色去做告警**——告警是下面 [RiskNotice] 那块黄底棕字。
 *
 * 内部走 `BasicComponent`（**不传 onClick**：它不是可点条目，不能有按下反馈），
 * `insideMargin` 直接给 18×16，等价于 HyperIsland 那层 padding。
 *
 * 弹层和二级页那两块未绑定的卡片共用一份，改版式只改这里。
 */
@Composable
fun HintCard(text: String, modifier: Modifier = Modifier) {
    GlassCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 16.dp,
        colors = GlassCardDefaults.colors(
            color = MiuixTheme.colorScheme.secondaryContainer,
            contentColor = MiuixTheme.colorScheme.onSecondaryContainer,
        ),
    ) {
        BasicComponent(insideMargin = PaddingValues(horizontal = 18.dp, vertical = 16.dp)) {
            Text(
                text = text,
                fontSize = MiuixTheme.textStyles.body2.fontSize,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

/**
 * 黄底棕字的风险提示。
 *
 * 配色沿用凭证卡「过期」那组（`AccountDetailSheet.HintCard` 同款）：
 * 浅色 `0xFFFFF3D6` / 深色 `0xFF3A2D12`，字色 `0xFF704D00` / `0xFFFFD978`。
 * 顶部那块提示是普通卡片（"这是什么"），这块是警告（"想清楚再用"），
 * 两者必须一眼能分开，所以只有这块上黄底。
 */
@Composable
fun RiskNotice() {
    val dark = isInDarkTheme()
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = CardCornerRadius,
        colors = GlassCardDefaults.colors(
            color = if (dark) Color(0xFF3A2D12) else Color(0xFFFFF3D6),
        ),
    ) {
        Text(
            text = SIGNIN_RISK_NOTICE,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
            fontSize = 13.sp,
            color = if (dark) Color(0xFFFFD978) else Color(0xFF704D00),
        )
    }
}

/**
 * 错误提示卡（红字 + 浅红底），照 KernelSU-Style-UI-Kit 的 `WarningCard` 默认（Error）档：
 * - 非动态色：浅色底 `0xFFF8E2E2` / 深色底 `0xFF310808`，字色都是 `0xFFF72727`；
 * - 开启动态取色时走 Miuix 的 `errorContainer` / `onErrorContainer` 配色规范。
 *
 * 弹层里的失败原因（凭证没认出来、HAR 里没有请求……）以前是一行裸红字，摊在玻璃上
 * 又轻又容易和旁边的说明混在一起；收进一张圆角底卡里才读得出「这是错误」。
 */
@Composable
fun ErrorNotice(text: String, modifier: Modifier = Modifier) {
    val dark = isInDarkTheme()
    val containerColor = if (MiuixTheme.isDynamicColor) {
        MiuixTheme.colorScheme.errorContainer
    } else if (dark) {
        Color(0xFF310808)
    } else {
        Color(0xFFF8E2E2)
    }
    val contentColor = if (MiuixTheme.isDynamicColor) {
        MiuixTheme.colorScheme.onErrorContainer
    } else {
        Color(0xFFF72727)
    }
    GlassCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 16.dp,
        colors = GlassCardDefaults.colors(
            color = containerColor,
            contentColor = contentColor,
        ),
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
            fontSize = 14.sp,
            color = contentColor,
        )
    }
}

@Composable
private fun ClearCredentialDialog(
    show: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    GlassDialog(
        backdrop = LocalPageBackdrop.current,
        show = show,
        title = "清除凭证",
        onDismissRequest = onDismiss,
    ) {
        Column {
            Text(
                text = "将删除本机保存的这段凭证和对应的缓存，删除后需要重新抓一次才能再用。",
                fontSize = 14.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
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
                    role = GlassDialogButtonRole.Destructive,
                    onClick = onConfirm,
                ) {
                    Text("清除")
                }
            }
        }
    }
}

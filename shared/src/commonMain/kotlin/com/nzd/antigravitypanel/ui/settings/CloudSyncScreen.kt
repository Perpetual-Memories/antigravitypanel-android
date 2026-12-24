package com.nzd.antigravitypanel.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.nzd.antigravitypanel.data.cloud.CloudSyncRules
import com.nzd.antigravitypanel.data.cloud.CloudSyncState
import com.nzd.antigravitypanel.ui.component.BarBackdropContent
import com.nzd.antigravitypanel.ui.component.BarBlurHost
import com.nzd.antigravitypanel.ui.component.GlassBackButton
import com.nzd.antigravitypanel.ui.component.LocalPageBackdrop
import com.nzd.antigravitypanel.ui.component.imageVector
import com.nzd.antigravitypanel.ui.component.overScrollTopAppBar
import com.nzd.antigravitypanel.ui.component.rememberTopBarOverlap
import com.nzd.antigravitypanel.utils.shouldShowSplitPane
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Hide
import top.yukonga.miuix.kmp.icon.symbol.Show
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.MiuixTheme.colorScheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

/** 云同步二级页的全部交互回调。文本字段用草稿值传入，由调用方决定何时落盘。 */
data class CloudSyncActions(
    val onBack: () -> Unit,
    val onEnabledChange: (Boolean) -> Unit,
    val onFreqChange: (Int) -> Unit,
    /** 「保留最近同步份数」：3/5/…/50，0 = 全部保留。 */
    val onKeepChange: (Int) -> Unit,
    val onWifiOnlyChange: (Boolean) -> Unit,
    val onSyncCredentialsChange: (Boolean) -> Unit,
    /** (服务器地址, 账号, 应用密码, 远端目录)。 */
    val onSaveConnection: (String, String, String, String) -> Unit,
    /** (服务器地址, 账号, 应用密码)。不落盘，只测连通。 */
    val onTestConnection: (String, String, String) -> Unit,
    /** (服务器地址, 账号, 应用密码, 远端目录)：先保存再立即同步。 */
    val onSyncNow: (String, String, String, String) -> Unit,
)

/**
 * 输入框文字的样式：修字母 g / j / y 的降部被裁，**不靠加大外框内边距**。
 *
 * 裁切线在文本自己的行盒里（BasicTextField 按 textStyle 的行高给内部文字限高，
 * 行盒比字形实际降部矮时下半截就被切掉）。外框高度回退为默认 `insideMargin`：
 * - 行高用 `em`（随 fontSize 等比缩放，系统非线性字体缩放时也不会被吃掉比例），给到 1.7 倍；
 * - `LineHeightStyle(trim = None)` 不裁剪行盒上下留白；
 * - `PlatformTextStyle(includeFontPadding = true)` 把字体的 ascent/descent 留白算进去，
 *   避免自定义字体的实际降部超出默认度量。
 */
private val CloudFieldLineHeight = 1.7f.em
private val CloudFieldLineHeightStyle = LineHeightStyle(
    alignment = LineHeightStyle.Alignment.Center,
    trim = LineHeightStyle.Trim.None,
)

/**
 * 「设置 → 云同步」二级页。
 *
 * 版式沿用主题二级页（GlassTopAppBar + 分组 Card）。连接字段是草稿态：
 * 开关 / 频率这类离散选项点了立即生效，文字输入由「保存连接配置」「测试连接」「立即同步」
 * 三个按钮各自提交（测试连接只用草稿，不要求先保存成功）。
 */
@Suppress("DEPRECATION")
@Composable
fun CloudSyncScreen(
    state: CloudSyncState,
    liquidGlassEnabled: Boolean,
    actions: CloudSyncActions,
) {
    val scrollBehavior = MiuixScrollBehavior()
    val listState = rememberLazyListState()
    val topBarOverlap by rememberTopBarOverlap(listState, scrollBehavior)
    val wide = shouldShowSplitPane()

    val urlField = rememberTextFieldState(state.config.url)
    val userField = rememberTextFieldState(state.config.username)
    val dirField = rememberTextFieldState(state.config.remoteDir)
    var password by remember { mutableStateOf(state.config.password) }
    var showPassword by remember { mutableStateOf(false) }
    val fieldTextStyle = MiuixTheme.textStyles.main.copy(
        lineHeight = CloudFieldLineHeight,
        lineHeightStyle = CloudFieldLineHeightStyle,
        platformStyle = PlatformTextStyle(includeFontPadding = true),
    )

    BarBlurHost(enabled = liquidGlassEnabled) {
        val pageBackdrop = LocalPageBackdrop.current
        Scaffold(
            topBar = {
                GlassTopAppBar(
                    title = "云同步(Beta)",
                    isContentScrolled = topBarOverlap,
                    backdrop = pageBackdrop,
                    progressiveBlur = true,
                    expandable = !wide,
                    scrollBehavior = scrollBehavior,
                    navigationIcon = { GlassBackButton(onBack = actions.onBack) },
                )
            },
        ) { innerPadding ->
            BarBackdropContent(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .scrollEndHaptic()
                        .overScrollTopAppBar(scrollBehavior)
                        .nestedScroll(scrollBehavior.nestedScrollConnection),
                    contentPadding = PaddingValues(
                        top = innerPadding.calculateTopPadding(),
                        bottom = innerPadding.calculateBottomPadding() + 24.dp,
                    ),
                    overscrollEffect = null,
                ) {
                    // 1) 同步开关：总开关 + 状态 + 测试 / 立即同步
                    item(key = "switch") {
                        CloudSyncGroup(title = "同步开关") {
                            SwitchPreference(
                                title = "启用云同步",
                                summary = "关闭后不再自动同步；已上传到云端的快照不会被删除",
                                insideMargin = SettingsItemMargin,
                                checked = state.config.enabled,
                                onCheckedChange = actions.onEnabledChange,
                            )
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 18.dp, end = 18.dp, top = 4.dp, bottom = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                CloudStatusLine(
                                    label = "上次同步",
                                    value = if (state.lastSyncAtSec > 0) {
                                        CloudSyncRules.formatDateTime(state.lastSyncAtSec)
                                    } else {
                                        "从未同步"
                                    },
                                )
                                CloudStatusLine(
                                    label = "上次结果",
                                    value = cloudLastResultText(state),
                                    error = !state.running && state.lastError.isNotBlank(),
                                )
                                // 同步完成 / 失败已并进「上次结果」行；这里只显示测试连接、等待 Wi-Fi 等其它操作提示。
                                // 保存结果已经在「连接配置」卡里原地显示，不在这里重复。
                                if (state.notice.isNotBlank() &&
                                    !state.notice.startsWith("保存失败") &&
                                    state.notice != "连接配置已保存"
                                ) {
                                    Text(
                                        text = state.notice,
                                        fontSize = 13.sp,
                                        lineHeight = 19.sp,
                                        color = if (state.noticeIsError) colorScheme.error else colorScheme.primary,
                                        modifier = Modifier.padding(top = 2.dp),
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Button(
                                    onClick = {
                                        actions.onTestConnection(
                                            urlField.text.toString(),
                                            userField.text.toString(),
                                            password,
                                        )
                                    },
                                    enabled = !state.testing && !state.running,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Text(if (state.testing) "测试中…" else "测试连接")
                                }
                                Button(
                                    onClick = {
                                        actions.onSyncNow(
                                            urlField.text.toString(),
                                            userField.text.toString(),
                                            password,
                                            dirField.text.toString(),
                                        )
                                    },
                                    enabled = !state.running && !state.testing,
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.buttonColorsPrimary(),
                                ) {
                                    Text(if (state.running) "同步中…" else "立即同步")
                                }
                            }
                        }
                    }

                    // 2) 连接配置：服务器地址 / 账号 / 应用密码 / 远端目录
                    // 字段块的内边距与行间距对齐 HyperIsland 的 AI 参数卡片：
                    // Column(padding(16.dp), spacedBy(14.dp))
                    item(key = "connection") {
                        CloudSyncGroup(title = "连接配置") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                GlassTextField(
                                    state = urlField,
                                    label = "服务器地址（https）",
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = !state.running && !state.testing,
                                    textStyle = fieldTextStyle,
                                    lineLimits = TextFieldLineLimits.SingleLine,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                                )
                                GlassTextField(
                                    state = userField,
                                    label = "账号（坚果云注册邮箱）",
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = !state.running && !state.testing,
                                    textStyle = fieldTextStyle,
                                    lineLimits = TextFieldLineLimits.SingleLine,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                                )
                                GlassTextField(
                                    value = password,
                                    onValueChange = { password = it },
                                    label = "应用密码（不是登录密码）",
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = !state.running && !state.testing,
                                    singleLine = true,
                                    textStyle = fieldTextStyle,
                                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                    visualTransformation = if (showPassword) {
                                        VisualTransformation.None
                                    } else {
                                        PasswordVisualTransformation()
                                    },
                                    trailingIcon = {
                                        IconButton(onClick = { showPassword = !showPassword }) {
                                            Icon(
                                                imageVector = if (showPassword) {
                                                    MiuixIcons.Symbol.Hide.imageVector
                                                } else {
                                                    MiuixIcons.Symbol.Show.imageVector
                                                },
                                                contentDescription = if (showPassword) "隐藏应用密码" else "显示应用密码",
                                                tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
                                            )
                                        }
                                    },
                                )
                                GlassTextField(
                                    state = dirField,
                                    label = "远端目录",
                                    modifier = Modifier.fillMaxWidth(),
                                    enabled = !state.running && !state.testing,
                                    textStyle = fieldTextStyle,
                                    lineLimits = TextFieldLineLimits.SingleLine,
                                )
                                Button(
                                    onClick = {
                                        actions.onSaveConnection(
                                            urlField.text.toString(),
                                            userField.text.toString(),
                                            password,
                                            dirField.text.toString(),
                                        )
                                    },
                                    enabled = !state.running && !state.testing,
                                    modifier = Modifier.fillMaxWidth(),
                                    colors = ButtonDefaults.buttonColorsPrimary(),
                                ) {
                                    Text("保存连接配置")
                                }
                                if (state.notice.startsWith("保存失败") || state.notice == "连接配置已保存") {
                                    Text(
                                        text = state.notice,
                                        fontSize = 12.sp,
                                        lineHeight = 18.sp,
                                        color = if (state.noticeIsError) colorScheme.error else colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }

                    // 3) 自动同步：频率 / 仅 Wi-Fi / 同步登录凭证
                    item(key = "auto") {
                        CloudSyncGroup(title = "自动同步") {
                            GlassDropdownPreference(
                                backdrop = pageBackdrop,
                                title = "自动同步频率",
                                items = CloudSyncRules.FREQ_OPTIONS.map { CloudSyncRules.freqLabel(it) },
                                selectedIndex = CloudSyncRules.FREQ_OPTIONS
                                    .indexOf(state.config.freqDays)
                                    .coerceAtLeast(0),
                                insideMargin = SettingsItemMargin,
                                onSelectedIndexChange = { index ->
                                    CloudSyncRules.FREQ_OPTIONS.getOrNull(index)?.let(actions.onFreqChange)
                                },
                            )
                            GlassDropdownPreference(
                                backdrop = pageBackdrop,
                                title = "保留最近同步份数",
                                items = CloudSyncRules.KEEP_SNAPSHOTS_OPTIONS.map {
                                    CloudSyncRules.keepSnapshotsLabel(it)
                                },
                                selectedIndex = CloudSyncRules.KEEP_SNAPSHOTS_OPTIONS
                                    .indexOf(state.config.keepSnapshots)
                                    .coerceAtLeast(0),
                                insideMargin = SettingsItemMargin,
                                onSelectedIndexChange = { index ->
                                    CloudSyncRules.KEEP_SNAPSHOTS_OPTIONS.getOrNull(index)
                                        ?.let(actions.onKeepChange)
                                },
                            )
                            SwitchPreference(
                                title = "仅 Wi-Fi 连接时同步",
                                summary = "移动网络下跳过自动同步；手动点「立即同步」不受限制",
                                insideMargin = SettingsItemMargin,
                                checked = state.config.wifiOnly,
                                onCheckedChange = actions.onWifiOnlyChange,
                            )
                            SwitchPreference(
                                title = "同步登录凭证",
                                summary = "默认关闭。开启后账号 Cookie 与各套签到凭证会随全量快照以明文保存到坚果云，用于换机免登录",
                                insideMargin = SettingsItemMargin,
                                checked = state.config.syncCredentials,
                                onCheckedChange = actions.onSyncCredentialsChange,
                            )
                        }
                    }
                }
            }
        }
    }
}

/** 「上次结果」行：成功时把上传快照的对局 / 详情数并成同一句，不再单独弹提示。 */
private fun cloudLastResultText(state: CloudSyncState): String = when {
    state.running -> "同步中…"
    state.lastError.isNotBlank() -> "失败：${state.lastError}"
    state.lastSyncAtSec > 0 -> buildString {
        append("成功")
        if (state.lastMatchCount > 0 || state.lastDetailCount > 0) {
            append(" · ${state.lastMatchCount}场对局")
            if (state.lastDetailCount > 0) append("、${state.lastDetailCount}局详情")
        }
    }
    else -> "尚未同步"
}

@Composable
private fun CloudStatusLine(label: String, value: String, error: Boolean = false) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = label,
            fontSize = 14.sp,
            color = colorScheme.onSurfaceVariantSummary,
        )
        Spacer(Modifier.weight(1f))
        Text(
            text = value,
            fontSize = 14.sp,
            color = if (error) colorScheme.error else colorScheme.onSurface,
        )
    }
}

@Composable
private fun CloudSyncGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column {
        SmallTitle(
            text = title,
            modifier = Modifier.padding(top = 4.dp),
        )
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, bottom = 6.dp),
            content = content,
        )
    }
}

package com.nzd.antigravitypanel.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nzd.antigravitypanel.data.export.MatchExportFormat
import com.nzd.antigravitypanel.data.settings.OverviewSignInItem
import com.nzd.antigravitypanel.data.settings.ScoreUnitTarget
import com.nzd.antigravitypanel.data.settings.UserSettings
import com.nzd.antigravitypanel.ui.component.MaterialGlyphs
import com.nzd.antigravitypanel.ui.component.openUrl
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.DropdownArrowEndAction
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Snackbar
import top.yukonga.miuix.kmp.basic.SnackbarHost
import top.yukonga.miuix.kmp.basic.SnackbarHostState
import top.yukonga.miuix.kmp.basic.Text
// 图标是 extended 包里声明在 MiuixIcons 上的扩展属性，所以两行都要：
// 没有 extended.* 那行，MiuixIcons.Symbol.Import.imageVector 会 unresolved。
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Contacts
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Import
import top.yukonga.miuix.kmp.icon.symbol.Pause
import top.yukonga.miuix.kmp.icon.symbol.Remove1
import top.yukonga.miuix.kmp.icon.symbol.Share
import top.yukonga.miuix.kmp.icon.symbol.Info
import top.yukonga.miuix.kmp.icon.symbol.Refresh
import top.yukonga.miuix.kmp.icon.symbol.Theme
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.icon.symbol.UploadCloud
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import com.nzd.antigravitypanel.ui.component.imageVector
import com.nzd.antigravitypanel.ui.component.GlassMenuLayer
import com.nzd.antigravitypanel.ui.component.rememberGlassMenuState
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.glass.GlassPopup
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import com.nzd.antigravitypanel.ui.component.LocalPageBackdrop

/**
 * 「其他」组里的下载入口：金山文档汇总页，收录 PC 端和 Android 端的下载链接。
 *
 * ⚠️ 必须带 scheme：`www.kdocs.cn/...` 这样没有 scheme 的串，
 * `Uri.parse` 会把它当**相对路径**处理，ACTION_VIEW 匹配不到任何 Activity，
 * 点了就静默没反应（`openUrl` 内部 `runCatching` 会把异常吃掉）。
 */
const val PC_DOWNLOAD_URL = "https://www.kdocs.cn/l/ck97gMP58466"

data class SettingsUiState(
    val retentionMonths: Int = UserSettings.DEFAULT_RETENTION_MONTHS,
    val autoRefreshMinutes: Int = UserSettings.ON_OPEN,
    /** 「概览页顶栏显示账号信息」（见 `UserSettings.setTopBarAccount`）。 */
    val topBarAccountEnabled: Boolean = UserSettings.DEFAULT_TOP_BAR_ACCOUNT,
    /**
     * 「调整概览页显示的签到项目」（见 `UserSettings.setOverviewSignInItems`）。
     * 多选集合，默认四块全显示；只影响概览卡片，每日签到二级页不受影响。
     */
    val overviewSignInItems: Set<OverviewSignInItem> = OverviewSignInItem.DEFAULT,
    /** 「积分显示单位」：哪些页面折成万（见 `UserSettings.setScoreWanTargets`）。 */
    val scoreWanTargets: Set<ScoreUnitTarget> = ScoreUnitTarget.DEFAULT,
    /** 「用综合分替换经济转化」（见 `UserSettings.setCompositeScore`）。 */
    val compositeScoreEnabled: Boolean = UserSettings.DEFAULT_COMPOSITE_SCORE,

    /**
     * 「在历史战绩页隐藏机甲战对局」（见 `UserSettings.setHideMechaMatches`）。
     * 默认**开**：机甲局多且不进统计口径，混在列表里会把猎场 / 塔防挤下去。
     */
    val hideMechaMatches: Boolean = UserSettings.DEFAULT_HIDE_MECHA_MATCHES,

    /**
     * 「代理模式（暂停官方同步）」（见 `UserSettings.setProxyMode`）。默认**关**。
     *
     * ⚠️ 这个值只反映**当前这次进程**里的开关状态。落盘的是"下一次启动要保护一轮"
     * 的一次性标记，不是开关本身 —— 所以重启后这里必然读到 false。
     * 别拿它去反推"用户上次是不是开着代理模式"。
     */
    val proxyModeEnabled: Boolean = false,
)

/**
 * 设置。
 *
 * 版式照 HyperIsland 的 `SettingsPage`：每组一个 `SmallTitle` + 一张 `Card`，
 * 条目全部带一个灰色图标、**不带任何说明文字**，选项当前值由控件自己显示。
 *
 * 三处间距直接抄 HyperIsland 的 `MiuixComponents.kt`：
 * - `PagePadding`：整页横向留白，卡片从这里开始，不是顶到屏幕边缘
 * - `SectionTitleMargin`：组标题的内边距，横向值和条目一致，标题才正好和条目文字对齐
 * - `SettingsItemMargin`：条目的内边距 18dp×14dp
 *
 * 图标用 `onSurfaceVariantActions`（miuix 给箭头 / 次要图标的那档灰）——
 * HyperIsland 用的是 `onBackground`（纯黑），这里要的是"退到后面去"的灰。
 *
 * 之前每个条目下面都跟一行说明，想法是"用户不懂就写在旁边"，实际效果是
 * 一屏里半屏是灰字，真正要点的那几个反而被淹了。全都删掉，看不懂的进二级页再说。
 */
@Composable
fun SettingsScreen(
    state: SettingsUiState,
    onAutoRefreshChange: (Int) -> Unit,
    onRetentionMonthsChange: (Int) -> Unit,
    onTopBarAccountChange: (Boolean) -> Unit,
    /** 「调整概览页显示的签到项目」：切换**一个**项目（读当前值再翻，理由同积分单位）。 */
    onOverviewSignInItemToggle: (OverviewSignInItem) -> Unit,
    /**
     * 「积分显示单位」：切换**一个**页面的单位。
     *
     * 传"切哪一项"而不是"算好的整份集合"：弹层里的条目是组合期拍下的快照，
     * 连点两项时第二下拿到的可能是旧集合（结果就是点了没反应、或者两项一起变）。
     * 让调用方去读**当前**的落盘值再翻，怎么点都不会丢。
     */
    onScoreUnitToggle: (ScoreUnitTarget) -> Unit,
    onCompositeScoreChange: (Boolean) -> Unit,
    onHideMechaMatchesChange: (Boolean) -> Unit,
    onProxyModeChange: (Boolean) -> Unit,
    onClearLocalData: () -> Unit,
    onOpenTheme: () -> Unit,
    onOpenAbout: () -> Unit,
    /** 云同步是否已开启且账号 / 应用密码等连接配置完整（副标题变绿的条件）。 */
    cloudReady: Boolean,
    /** 云同步入口的摘要文案（已开启 · 每 7 天 · 上次同步… / 未开启）。 */
    cloudSummary: String,
    onOpenCloudSync: () -> Unit,
    /** 数据组：导出整包（zip，含凭证 / 战绩 / 地图分布）。 */
    onExportData: () -> Unit,
    /** 数据组：导入整包（读本应用导出的 zip，也兼容早期的对局 JSON）。 */
    onImportData: () -> Unit,
    onExportMatches: (MatchExportFormat) -> Unit,
    modifier: Modifier = Modifier,
    /** Scaffold 给的顶栏 / 底栏高度。加在滚动容器的上下，内容仍从顶栏底下穿过。 */
    insets: PaddingValues = PaddingValues(0.dp),
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    // 浅色主题用深一点的绿保证小字可读，深色主题用系统亮绿
    val cloudReadyGreen = if (MiuixTheme.colorScheme.background.luminance() < 0.5f) {
        Color(0xFF30D158)
    } else {
        Color(0xFF248A3D)
    }
    // 清空本地数据不可撤销，点一下就把几百场对局抹了 —— 必须再确认一次
    var confirmClear by remember { mutableStateOf(false) }
    // 导出的 zip 里是**明文的登录凭证**，先讲清楚再让用户选保存位置
    var confirmExportData by remember { mutableStateOf(false) }
    // 导出要先选格式：文件写到哪儿由系统对话框决定，格式只有用户知道想要哪种
    var exportFormatDialog by remember { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                // 甩到列表顶 / 底时的一记轻振动（NexioSchedule 同款）
                .scrollEndHaptic()
                .padding(horizontal = PagePadding)
                .padding(
                    top = insets.calculateTopPadding(),
                    bottom = insets.calculateBottomPadding(),
                ),
        ) {
            // 云同步放在设置页最上方：常驻入口，摘要能一眼看到是否开启 / 上次同步时间
            SectionTitle(text = "云同步(Beta)")
            PreferenceCard {
                ArrowPreference(
                    title = "云同步(Beta)",
                    summary = cloudSummary,
                    summaryColor = BasicComponentDefaults.summaryColor(
                        color = if (cloudReady) cloudReadyGreen else MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    ),
                    startAction = { PreferenceIcon(MiuixIcons.Symbol.UploadCloud.imageVector) },
                    insideMargin = SettingsItemMargin,
                    onClick = onOpenCloudSync,
                )
            }

            SectionTitle(text = "外观")
            PreferenceCard {
                // 顶栏那颗账号胶囊（头像 + 昵称 + 分区）的开关**就摆在外观组里**。
                // 它和主题一样属于"看起来的样子"，压到主题那个二级页里没人找得到 ——
                // 二级页给的是"整体外观怎么配"，这个是单个功能的开合。
                SwitchPreference(
                    title = "概览页顶栏显示账号信息",
                    startAction = { PreferenceIcon(MiuixIcons.Symbol.Contacts.imageVector) },
                    insideMargin = SettingsItemMargin,
                    checked = state.topBarAccountEnabled,
                    onCheckedChange = onTopBarAccountChange,
                )
                // 概览那张签到卡把四块签到纵向排开，用户可以像积分单位那样逐项勾选显示哪些。
                // 只影响概览卡片：未勾选的照样请求 / 自动领，二级页照旧全部显示；
                // 副标题写清"不影响二级页"，避免被读成关掉签到或领取。
                MultiSelectDropdownPreference(
                    title = "调整概览页显示的签到项目",
                    summary = "不影响每日签到二级页面显示",
                    items = OverviewSignInItem.entries,
                    labelOf = { it.label },
                    selected = state.overviewSignInItems,
                    onToggle = onOverviewSignInItemToggle,
                    startAction = { PreferenceIcon(MiuixIcons.Symbol.Tune.imageVector) },
                    insideMargin = SettingsItemMargin,
                )
                // 主题单独进二级页（照 HyperIsland：外观 → 主题），
                // 一级页只给入口，具体开关在里面
                ArrowPreference(
                    title = "主题",
                    startAction = { PreferenceIcon(MiuixIcons.Symbol.Theme.imageVector) },
                    insideMargin = SettingsItemMargin,
                    onClick = onOpenTheme,
                )
                // 积分显示单位紧跟在「主题」后面：它也是"数字长什么样"这件事。
                // 用下拉而不是开关，是因为三个页面各有各的偏好（扫读的用万、核对的用全量），
                // 一个总开关满足不了；**多选**靠 collapseOnSelection = false 实现 ——
                // 默认行为是点一项就收起弹层，那样连点两项都得重新展开。
                // 标题直接写明"以万为单位显示"，行下不再挂副标题：勾选状态全在弹层的勾上。
                MultiSelectDropdownPreference(
                    title = "积分以万为单位显示",
                    items = ScoreUnitTarget.entries,
                    labelOf = { it.label },
                    selected = state.scoreWanTargets,
                    onToggle = onScoreUnitToggle,
                    startAction = { PreferenceIcon(MaterialGlyphs.Scoreboard) },
                    insideMargin = SettingsItemMargin,
                )
            }

            SectionTitle(text = "数据")
            PreferenceCard {
                GlassDropdownPreference(
                    backdrop = LocalPageBackdrop.current,
                    title = "自动刷新",
                    items = UserSettings.AUTO_REFRESH_OPTIONS
                        .map { UserSettings.autoRefreshLabel(it) },
                    selectedIndex = UserSettings.AUTO_REFRESH_OPTIONS
                        .indexOf(state.autoRefreshMinutes)
                        .coerceAtLeast(0),
                    startAction = { PreferenceIcon(MiuixIcons.Symbol.Refresh.imageVector) },
                    insideMargin = SettingsItemMargin,
                    showValue = true,
                    onSelectedIndexChange = { index ->
                        val minutes = UserSettings.AUTO_REFRESH_OPTIONS.getOrNull(index)
                            ?: UserSettings.ON_OPEN
                        onAutoRefreshChange(minutes)
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                "已设置为${UserSettings.autoRefreshLabel(minutes)}，" +
                                    "也可以点概览右上角按钮随时手动刷新",
                            )
                        }
                    },
                )
                GlassDropdownPreference(
                    backdrop = LocalPageBackdrop.current,
                    title = "本地保留",
                    items = UserSettings.OPTIONS.map { UserSettings.labelOf(it) },
                    selectedIndex = UserSettings.OPTIONS.indexOf(state.retentionMonths)
                        .coerceAtLeast(0),
                    startAction = { PreferenceIcon(MaterialGlyphs.Save) },
                    insideMargin = SettingsItemMargin,
                    showValue = true,
                    onSelectedIndexChange = { index ->
                        UserSettings.OPTIONS.getOrNull(index)?.let(onRetentionMonthsChange)
                    },
                )
                // 机甲局不进统计口径，但场次密、一屏能占掉大半列表，很多人只想看猎场 / 塔防。
                // 摆在「数据」组是因为它决定"这一页摆哪些记录"，和保留期是同一类意图；
                // 副标题必须写清"只是不显示"，否则会有人以为机甲数据被删了。
                SwitchPreference(
                    title = "在历史战绩页隐藏机甲战对局",
                    summary = "仅隐藏对局，但在概览页今日机甲战卡片中会保持记录",
                    startAction = { PreferenceIcon(MaterialGlyphs.History) },
                    insideMargin = SettingsItemMargin,
                    checked = state.hideMechaMatches,
                    onCheckedChange = onHideMechaMatchesChange,
                )
                // ---- 迁移：整包进出 ----
                // 这两条放在「数据」组而不是「实验性功能」：它们是常规的换机流程，
                // 用户翻设置找的就是"数据"这一组。
                ArrowPreference(
                    title = "导出数据",
                    startAction = { PreferenceIcon(MiuixIcons.Symbol.Remove1.imageVector) },
                    insideMargin = SettingsItemMargin,
                    onClick = { confirmExportData = true },
                )
                ArrowPreference(
                    title = "导入数据",
                    startAction = { PreferenceIcon(MiuixIcons.Symbol.Import.imageVector) },
                    insideMargin = SettingsItemMargin,
                    onClick = onImportData,
                )
                // 清空永远放这一组的最后一个：它和上面两条都是"动数据"，
                // 但只有它不可撤销，紧贴着别的按钮容易被顺手点到
                ArrowPreference(
                    title = "清空本地数据",
                    startAction = { PreferenceIcon(MiuixIcons.Symbol.Delete.imageVector) },
                    insideMargin = SettingsItemMargin,
                    onClick = { confirmClear = true },
                )
            }

            // 实验性功能放在最后一组之前：它面向本地调试，不该混进日常操作
            SectionTitle(text = "实验性功能")
            PreferenceCard {
                // 综合分是"同一份数据换一种读法"：不发请求、不改落盘，
                // 关掉就能原样回到「经济转化」那个比值，所以敢默认开。
                // 具体算法长按详情页那一格能看到。
                SwitchPreference(
                    title = "用综合分替换经济转化",
                    startAction = { PreferenceIcon(MaterialGlyphs.Calculate) },
                    insideMargin = SettingsItemMargin,
                    checked = state.compositeScoreEnabled,
                    onCheckedChange = onCompositeScoreChange,
                )
                // 代理模式：给"必须用代理才能打开 wiki 的地区"留一个安全窗口。
                // 开了之后 App 一个官方请求都不发（签到/领取也停），免得带凭证的请求
                // 从境外 IP 出去。⚠️ 重启 App 会自动关掉，不会长期漏签。
                SwitchPreference(
                    title = "临时停止同步数据（代理模式）",
                    summary = "开启后 App 不再请求任何官方接口，方便挂代理访问 Wiki。重启应用后自动关闭。",
                    startAction = { PreferenceIcon(MiuixIcons.Symbol.Pause.imageVector) },
                    insideMargin = SettingsItemMargin,
                    checked = state.proxyModeEnabled,
                    onCheckedChange = onProxyModeChange,
                )
                ArrowPreference(
                    title = "导出历史战绩为纯文本格式",
                    startAction = { PreferenceIcon(MiuixIcons.Symbol.Share.imageVector) },
                    insideMargin = SettingsItemMargin,
                    onClick = { exportFormatDialog = true },
                )
            }

            // 「其他」放在最后一组，「关于」永远最后一项：它不是操作，是出口
            SectionTitle(text = "其他")
            PreferenceCard {
                // 下载入口是金山文档汇总页，同时收录 PC 端和 Android 端下载链接；
                // 放在「关于」上面，先给"还想装别的"再给"这是什么"。
                ArrowPreference(
                    title = "下载反重力数据面板",
                    summary = "收录 PC 端和 Android 端下载链接",
                    startAction = { PreferenceIcon(MaterialGlyphs.Computer) },
                    insideMargin = SettingsItemMargin,
                    onClick = { openUrl(PC_DOWNLOAD_URL) },
                )
                ArrowPreference(
                    title = "关于",
                    startAction = { PreferenceIcon(MiuixIcons.Symbol.Info.imageVector) },
                    insideMargin = SettingsItemMargin,
                    onClick = onOpenAbout,
                )
            }

            // 底栏是浮在内容上的，末尾留一块空白免得最后一项被压住
            Spacer(modifier = Modifier.fillMaxWidth().padding(bottom = 96.dp))
        }

        // 三个参数全按位置传：Miuix 的 SnackbarHost 参数名在不同版本间改过，
        // 逐个用名字反而容易被名字坑。
        SnackbarHost(
            snackbarHostState,
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 96.dp),
        ) { data -> Snackbar(data) }
    }

    ClearLocalDataDialog(
        show = confirmClear,
        onDismiss = { confirmClear = false },
        onConfirm = {
            confirmClear = false
            onClearLocalData()
        },
    )

    BackupExportDialog(
        show = confirmExportData,
        onDismiss = { confirmExportData = false },
        onConfirm = {
            confirmExportData = false
            onExportData()
        },
    )

    ExportFormatDialog(
        show = exportFormatDialog,
        onDismiss = { exportFormatDialog = false },
        onPick = { format ->
            exportFormatDialog = false
            onExportMatches(format)
        },
    )
}

/**
 * 选导出格式。
 *
 * 只有两个按钮，不给单选列表：这里是"选完立刻弹保存位置"，多一步确认没意义。
 * 说明文字里把"哪些局才有后半段数据"讲清楚 —— 否则导出来的表有一半是空的，
 * 用户只会以为是导出坏了。
 */
@Composable
private fun ExportFormatDialog(
    show: Boolean,
    onDismiss: () -> Unit,
    onPick: (MatchExportFormat) -> Unit,
) {
    GlassDialog(
        backdrop = LocalPageBackdrop.current,
        show = show,
        title = "导出为纯文本",
        onDismissRequest = onDismiss,
    ) {
        Text(
            text = "导出本机保存的全部对局。打开过详情页的对局会补上金币、" +
                "Boss 伤害、配装等单局数据，没有的就留空。内容全部使用英文和数字。",
            fontSize = 14.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        Row(modifier = Modifier.padding(top = 16.dp)) {
            GlassDialogButton(
                modifier = Modifier.weight(1f),
                role = GlassDialogButtonRole.Normal,
                onClick = { onPick(MatchExportFormat.CSV) },
            ) {
                Text("CSV")
            }
            Spacer(modifier = Modifier.width(12.dp))
            GlassDialogButton(
                modifier = Modifier.weight(1f),
                role = GlassDialogButtonRole.Normal,
                onClick = { onPick(MatchExportFormat.JSON) },
            ) {
                Text("JSON")
            }
        }
    }
}

/**
 * 导出数据包的确认。
 *
 * 这一步不是"多一次点击"：导出的 zip 里躺的是**明文的 cookie 和四套签到凭证**，
 * 拿到文件的人可以直接以用户身份操作账号。必须在系统保存对话框之前把这件事说清楚。
 */
@Composable
private fun BackupExportDialog(
    show: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    GlassDialog(
        backdrop = LocalPageBackdrop.current,
        show = show,
        title = "导出数据",
        onDismissRequest = onDismiss,
    ) {
        Text(
            text = "把登录凭证、签到凭证、全部战绩（含已缓存的单局详情）、" +
                "地图分布和设置打包成一个 zip 文件，换设备后可以直接导入。\n\n" +
                "包内是明文，请自己保管，不要发给别人。",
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
                role = GlassDialogButtonRole.Normal,
                onClick = onConfirm,
            ) {
                Text("导出")
            }
        }
    }
}

/**
 * 清空本地数据的二次确认。
 *
 * 这一步不能省：底下躺的是用户几个月累积的对局，删掉之后只能重新爬，
 * 而它旁边两个条目都是"选个值"的无害操作，误触的概率不低。
 */
@Composable
private fun ClearLocalDataDialog(
    show: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    GlassDialog(
        backdrop = LocalPageBackdrop.current,
        show = show,
        title = "清空本地数据",
        onDismissRequest = onDismiss,
    ) {
        Text(
            text = "将删除本机保存的全部对局记录，删除后无法恢复。Cookie 和登录状态不受影响。",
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
                Text("清空")
            }
        }
    }
}


/**
 * 多选下拉条目（「积分以万为单位显示」）：0.9.5 的 `GlassDropdownPreference` 只有单选
 * `selectedIndex`，放不下"三个页面各自要不要折成万"这种多选，所以照它的样子用
 * `BasicComponent` + `GlassPopup` 搭一个：弹层经根宿主渲染、点条目只回调不收起，
 * 勾/取消由调用方按当前值算（多选可以连着点）。
 */
@Composable
private fun <T> MultiSelectDropdownPreference(
    title: String,
    summary: String? = null,
    items: List<T>,
    labelOf: (T) -> String,
    selected: Set<T>,
    onToggle: (T) -> Unit,
    startAction: @Composable () -> Unit,
    insideMargin: PaddingValues,
) {
    val menu = rememberGlassMenuState()
    val dismiss = remember(menu) { menu::dismiss }
    val backdrop = LocalPageBackdrop.current
    var anchorBounds by remember { mutableStateOf(Rect.Zero) }

    GlassMenuLayer(menu) {
        GlassPopup(
            show = menu.isOpen,
            onDismissRequest = dismiss,
            anchorBounds = anchorBounds,
            backdrop = backdrop,
            horizontalAlignment = Alignment.End,
        ) {
            items.forEach { target ->
                GlassPopupItem(
                    text = labelOf(target),
                    selected = target in selected,
                    onClick = { onToggle(target) },
                )
            }
        }
    }

    BasicComponent(
        modifier = Modifier.onGloballyPositioned { anchorBounds = it.boundsInWindow() },
        title = title,
        summary = summary,
        startAction = startAction,
        insideMargin = insideMargin,
        role = Role.DropdownList,
        onClick = { if (menu.isOpen) dismiss() else menu.open() },
        endActions = {
            DropdownArrowEndAction(actionColor = MiuixTheme.colorScheme.onSurfaceVariantActions)
        },
    )
}

/** 一组的容器：条目自己带内边距，这里只负责把它们圈成一张卡。 */
@Composable
private fun PreferenceCard(content: @Composable () -> Unit) {
    Card(modifier = Modifier.fillMaxWidth()) {
        content()
    }
}

/** 组标题。横向 18dp 不是为了缩进，是为了和条目文字对齐（卡片外还有 16dp 页面留白）。 */
@Composable
private fun SectionTitle(text: String) {
    SmallTitle(
        text = text,
        modifier = Modifier.padding(top = 4.dp),
        insideMargin = SectionTitleMargin,
    )
}

@Composable
private fun PreferenceIcon(imageVector: ImageVector) {
    Icon(
        imageVector = imageVector,
        contentDescription = null,
        modifier = Modifier.padding(end = 16.dp),
        // 纯黑（深色模式下是白）—— HyperIsland 的 `SettingsIcon` 就是 `onBackground`
        tint = MiuixTheme.colorScheme.onBackground,
    )
}

/** 整页横向留白，和 HyperIsland 的 `horizontalContentPadding` 同源。 */
private val PagePadding = 16.dp

/** 条目内边距， HyperIsland `SettingsItemMargin`。主题的二级页也用同一份（同 package）。 */
internal val SettingsItemMargin = PaddingValues(horizontal = 18.dp, vertical = 14.dp)

/** 组标题内边距，横竖两边都比条目收一点。 */
private val SectionTitleMargin = PaddingValues(horizontal = 18.dp, vertical = 8.dp)

package com.nzd.antigravitypanel.ui.overview

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nzd.antigravitypanel.data.build.BuildPlan
import com.nzd.antigravitypanel.data.repo.MECHA_TODAY_GOAL
import com.nzd.antigravitypanel.data.repo.OverviewMode
import com.nzd.antigravitypanel.data.repo.RecentFive
import com.nzd.antigravitypanel.data.repo.countOf
import com.nzd.antigravitypanel.data.repo.formatPlaytime
import com.nzd.antigravitypanel.data.settings.OnlineCardContent
import com.nzd.antigravitypanel.data.settings.ScoreUnitTarget
import com.nzd.antigravitypanel.data.settings.SmallGoal
import com.nzd.antigravitypanel.data.settings.SmallGoalType
import com.nzd.antigravitypanel.data.settings.UserSettings
import com.nzd.antigravitypanel.domain.ActivityEvent
import com.nzd.antigravitypanel.domain.MapStatEntry
import com.nzd.antigravitypanel.domain.huntScore
import com.nzd.antigravitypanel.domain.mapNameOf
import com.nzd.antigravitypanel.domain.soonestActivities
import com.nzd.antigravitypanel.ui.build.BuildPlanCard
import com.nzd.antigravitypanel.ui.component.ActivityRow
import com.nzd.antigravitypanel.ui.component.InfoGrid
import com.nzd.antigravitypanel.ui.component.GlassMenuLayer
import com.nzd.antigravitypanel.ui.component.GlassPopupMenuItems
import com.nzd.antigravitypanel.ui.component.InfoText
import com.nzd.antigravitypanel.ui.component.LocalPageBackdrop
import com.nzd.antigravitypanel.ui.component.rememberGlassMenuState
import top.yukonga.miuix.kmp.glass.GlassPopup
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import com.nzd.antigravitypanel.ui.component.StatCard
import com.nzd.antigravitypanel.ui.component.statusGlyphPainter
import com.nzd.antigravitypanel.ui.format.formatCompact
import com.nzd.antigravitypanel.ui.format.formatDuration
import com.nzd.antigravitypanel.ui.format.formatScoreWithUnit
import com.nzd.antigravitypanel.ui.signin.QqGiftViewModel
import com.nzd.antigravitypanel.ui.signin.SignInCard
import com.nzd.antigravitypanel.ui.signin.SupercoreViewModel
import com.nzd.antigravitypanel.ui.signin.XinyueViewModel
import com.nzd.antigravitypanel.ui.signin.SignInViewModel
import com.nzd.antigravitypanel.ui.theme.isInDarkTheme
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.ChevronForward
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.ProgressIndicatorDefaults
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import com.nzd.antigravitypanel.ui.component.imageVector
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import com.nzd.antigravitypanel.ui.component.LocalPageBackdrop

/**
 * 概览页。布局照 HyperIsland 的 `OverviewPage`：
 * 顶部状态卡（左侧凭证状态 + 右侧两个数据卡）、下方指标卡、活动日历。
 *
 * 刷新按钮不在这里——它在页面自己的 TopAppBar 右侧（AppContent 里的 `RootPage`），
 * 和 HyperIsland 一样是跟着"应用名"标题走的。
 *
 * @param insets Scaffold 给的顶栏 / 底栏高度。列表**不裁掉**这块区域（内容要从
 *   顶栏底下穿过去给磨砂采样），而是靠 `contentPadding` 把首项顶到顶栏下面。
 */
@Composable
fun OverviewScreen(
    viewModel: OverviewViewModel,
    signInViewModel: SignInViewModel,
    qqGiftViewModel: QqGiftViewModel,
    xinyueViewModel: XinyueViewModel,
    supercoreViewModel: SupercoreViewModel,
    onOpenSignIn: () -> Unit,
    onOpenAccountDetail: () -> Unit,
    onOpenAllActivities: () -> Unit,
    onOpenBuildPlan: () -> Unit,
    plan: BuildPlan,
    /**
     * 僵尸猎场各图的统计（官方优先、逐图本地兜底），供「小目标」卡读进度。
     * 直接复用地图分布页那份口径（`MapDistributionViewModel.huntEntries`），不另发请求。
     */
    huntMapEntries: StateFlow<List<MapStatEntry>>,
    /**
     * 画在列表首项的大标题（应用名）。null = 不画。
     *
     * 顶栏摆账号胶囊时由调用方传进来：那会儿顶栏里不能留大标题（下滑会被收走），
     * 而用户要的是"应用名像状态卡那样跟着页面移动"，所以只能放进列表里。
     */
    inlineTitle: String? = null,
    /**
     * 设置对象（不是读好的值）：这一页在 pager 的 `remember` 闭包里，
     * 传值进来会钉死在第一帧 —— 用户在设置里改了积分单位，这里得立刻跟着变。
     */
    userSettings: UserSettings,
    modifier: Modifier = Modifier,
    insets: PaddingValues = PaddingValues(0.dp),
) {
    val state by viewModel.state.collectAsState()
    val signInState by signInViewModel.state.collectAsState()
    val qqState by qqGiftViewModel.state.collectAsState()
    val xinyueState by xinyueViewModel.state.collectAsState()
    val supercoreState by supercoreViewModel.state.collectAsState()
    var selectedEvent by remember { mutableStateOf<ActivityEvent?>(null) }

    // 积分单位：概览近五场这一格要不要折成万
    val scoreWanTargets by userSettings.scoreWanTargets.collectAsState()
    val scoreUseWan = ScoreUnitTarget.OVERVIEW_RECENT in scoreWanTargets

    // 「调整概览页显示的签到项目」。纯展示：未勾选的项目照样请求、照样自动领，
    // 只是不在这张卡里占行；二级页不受影响（那边不接可见集合）。
    val visibleSignInItems by userSettings.overviewSignInItems.collectAsState()

    // 在线时长卡：当前展示内容（在线时长 / 小目标）与小目标配置。
    val onlineCard by userSettings.overviewOnlineCard.collectAsState()
    val smallGoal by userSettings.smallGoal.collectAsState()
    val huntEntries by huntMapEntries.collectAsState()
    val scope = rememberCoroutineScope()
    var editingGoal by remember { mutableStateOf(false) }

    val recent = state.recent

    val listState = rememberLazyListState()
    // ⚠️ 顶栏摆账号胶囊时这一页的顶栏只有工具条（SmallTopAppBar），比带大标题时矮了一整行，
    // 于是列表的 contentPadding.top 也跟着变。**contentPadding 一变，LazyList 会保持首项
    // 当时的屏幕位置**，换算过来就是 scroll 不再是 0 —— 用户看到的就是
    // "打开软件页面自己下滑了一截"，手拉回顶部布局又是对的（说明布局没错，错的是初始滚动位置）。
    // 所以模式切换（以及首次进入）的那一帧把列表拉回顶部。key 只是布尔值，
    // 正常滚动不会触发它 —— 平时用户滚到哪儿就还在哪儿。
    LaunchedEffect(inlineTitle != null) {
        listState.scrollToItem(0)
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .overScrollVertical()
            // 甩到列表顶 / 底时的一记轻振动（NexioSchedule 同款）
            .scrollEndHaptic(),
        contentPadding = PaddingValues(
            start = 12.dp,
            top = if (inlineTitle != null) {
                // 摆账号胶囊时顶栏走 SmallTopAppBar（只有工具条），
                // [insets] 就是"状态栏 + 工具条"，应用名贴着它下沿 ——
                // 正好是它当大标题时的那条线（TopAppBar 里大标题就是
                // padding(top = CollapsedHeight) 起画的），一像素都不差。
                // ⚠️ 这里**不能再叠 12dp**：多叠多少，应用名和顶栏之间就多出多少缝。
                // ⚠️ 也**不要**去减 [insets]：那会把下面所有内容一起往上顶，
                // 看着就是"打开软件页面自己下滑了一截"。
                insets.calculateTopPadding()
            } else {
                12.dp + insets.calculateTopPadding()
            },
            end = 12.dp,
            bottom = 12.dp + insets.calculateBottomPadding(),
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // 顶栏摆账号胶囊时，顶栏里没有大标题（它会随下滑被收走），
        // 应用名改在这里画：它是列表的第一项，**跟着内容一起滚**，
        // 和下面的状态卡一个性质，而不是悬在页面上方不动。
        if (inlineTitle != null) {
            item(key = "title") {
                Text(
                    text = inlineTitle,
                    // 和 Miuix `TopAppBar` 的大标题同一档字号，只是位置换了。
                    // 横向 14dp + 列表自身的 12dp = 26dp，正好是 TopAppBarDefaults.TitlePadding，
                    // 应用名的左边缘和旧版大标题对齐
                    style = MiuixTheme.textStyles.title1,
                    color = MiuixTheme.colorScheme.onSurface,
                    modifier = Modifier
                        .padding(start = 14.dp)
                        // 补上 Miuix 大标题下面那 4dp（LargeTitleBottomPadding）：
                        // 从应用名到下面状态卡的距离要和它还在顶栏里当大标题时一模一样，
                        // 这样开关开了以后，屏幕上除了"这一行跟着内容滚"，别的什么都不动
                        .padding(bottom = 4.dp),
                )
            }
        }

        item(key = "status") {
            StatusGrid(
                status = state.cookieStatus,
                mode = state.mode,
                modeCount = state.stats.countOf(state.mode),
                mechaTodayCount = state.mechaTodayCount,
                playtimeSec = state.stats.playtime,
                verifying = state.cookieVerifying,
                onOpenAccountDetail = onOpenAccountDetail,
                onModeChange = viewModel::setMode,
                onlineCard = onlineCard,
                smallGoal = smallGoal,
                huntEntries = huntEntries,
                onSelectOnlineCard = { candidate ->
                    when (candidate) {
                        OnlineCardContent.PLAYTIME -> scope.launch {
                            userSettings.setOverviewOnlineCard(OnlineCardContent.PLAYTIME)
                        }
                        OnlineCardContent.SMALL_GOAL -> {
                            // 切到小目标就弹设置层；不先落盘也能弹，保存/清空时一起写
                            editingGoal = true
                        }
                    }
                },
            )
        }

        item(key = "signin") {
            SignInCard(
                status = signInState.status,
                available = signInState.available,
                loading = signInState.loading,
                // 小程序那块这一轮拉失败的原因。非空时第一行打叉，不能还挂着勾
                signInError = signInState.error,
                qqStatus = qqState.status,
                qqAvailable = qqState.available,
                qqBound = qqState.bound,
                qqError = qqState.error,
                qqLoading = qqState.loading,
                xinyueStatus = xinyueState.status,
                xinyueAvailable = xinyueState.available,
                xinyueBound = xinyueState.bound,
                xinyueError = xinyueState.error,
                xinyueLoading = xinyueState.loading,
                supercoreStatus = supercoreState.status,
                supercoreAvailable = supercoreState.available,
                supercoreBound = supercoreState.bound,
                supercoreError = supercoreState.error,
                supercoreLoading = supercoreState.loading,
                visibleSignInItems = visibleSignInItems,
                onClick = onOpenSignIn,
            )
        }

        if (state.error != null) {
            item(key = "error") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainer),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = state.error ?: "",
                            fontSize = 14.sp,
                            color = MiuixTheme.colorScheme.error,
                        )
                    }
                }
            }
        }

        item(key = "recent") {
            SmallTitle(text = "近五场数据统计")
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainer),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    if (recent == null) {
                        Text(
                            text = when {
                                state.loading -> "正在统计…"
                                else -> "还没有可统计的猎场对局"
                            },
                            fontSize = 14.sp,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        )
                    } else {
                        InfoGrid(items = recentMetrics(recent, scoreUseWan), columns = 3)
                    }
                }
            }
        }

        // Build 计划夹在近五场和活动日历之间：前两块是"打过了什么"，
        // 这一块是"接下来要刷什么"，放最后会变成永远滚不到的那一条
        item(key = "build") {
            BuildPlanCard(
                plan = plan,
                onClick = onOpenBuildPlan,
            )
        }

        item(key = "calendar") {
            SmallTitle(text = "活动日历")
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainer),
            ) {
                // 概览只放快截止的三场，剩下的进「更多活动」那页
                val shown = soonestActivities(state.activities)
                if (state.activities.isEmpty()) {
                    // 解析失败是静默的（它不该让整页挂掉），但"静默"很容易变成
                    // "永远查不出为什么是空的"。登录了却一条都没有，说明多半是接口结构变了，
                    // 把话说出来，别让用户以为游戏真的没活动。
                    Text(
                        text = when {
                            state.localOnly -> "活动日历需要登录后才会拉取"
                            state.cookieStatus == CookieStatus.OK ->
                                "没能读到活动，可能是接口结构变了"
                            else -> "暂无进行中或即将开始的活动"
                        },
                        modifier = Modifier.padding(16.dp),
                        fontSize = 14.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                } else {
                    Column {
                        shown.forEach { event ->
                            ActivityRow(
                                event = event,
                                onClick = { selectedEvent = event },
                            )
                        }
                        // 还有更多就给一个跳转入口，概览不该为了塞下全部活动无限拉长。
                        // 「更多」紧贴在最后一条下面，中间不再插线。
                        if (state.activities.size > shown.size) {
                            MoreActivitiesRow(
                                total = state.activities.size,
                                onClick = onOpenAllActivities,
                            )
                        }
                    }
                }
            }
        }
    }

    SmallGoalSheet(
        show = editingGoal,
        goal = smallGoal,
        onSave = { goal ->
            scope.launch { userSettings.saveSmallGoal(goal) }
            editingGoal = false
        },
        onClear = {
            scope.launch { userSettings.clearSmallGoal() }
            editingGoal = false
        },
        onDismiss = {
            // 还没存过小目标就直接关掉设置层：卡片退回在线时长，不摆一张空的小目标卡
            editingGoal = false
            if (smallGoal == null) scope.launch {
                userSettings.setOverviewOnlineCard(OnlineCardContent.PLAYTIME)
            }
        },
    )

    selectedEvent?.let { event ->
        GlassDialog(
            backdrop = LocalPageBackdrop.current,
            show = true,
            title = event.title,
            onDismissRequest = { selectedEvent = null },
        ) {
            Column {
                Text(
                    text = event.periodText(),
                    style = MiuixTheme.textStyles.body1,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                if (event.description.isNotBlank()) {
                    Text(
                        text = event.description,
                        modifier = Modifier.padding(top = 12.dp),
                        style = MiuixTheme.textStyles.body2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
                GlassDialogButton(
                    modifier = Modifier
                        .padding(top = 16.dp)
                        .fillMaxWidth(),
                    onClick = { selectedEvent = null },
                ) {
                    Text("好的")
                }
            }
        }
    }
}

/**
 * 近五场显示哪几格，取决于手上有什么数据。
 *
 * 登录态下六项都有；本地库（导入的 JSON）里没有 Boss 伤害 / 金币 / 全队伤害，
 * 那三格整个不出现 —— 补成 0 会让人误读，宁可少几格。
 * 击杀 / 胜场反过来只在本地统计里有，所以顺序也跟着变。
 *
 * 顺序按用户的排法固定成 3 列 × 2 行：
 * ```
 * 场均 Boss 伤害   场均通关时长   MVP 次数
 * 场均积分         场均金币       尽力 / 带飞局数
 * ```
 * 数据缺项时后面的格子依次往前补，不去占位留空洞（`InfoGrid` 会补齐末行）。
 *
 * @param scoreUseWan 从设置读：概览近五场这一格要不要折成万。
 */
private fun recentMetrics(recent: RecentFive, scoreUseWan: Boolean): List<Pair<String, String>> = buildList {
    recent.avgBossDamage?.let { add("场均 Boss 伤害" to formatCompact(it)) }
    recent.avgDuration?.let { add("场均通关时长" to formatDuration(it)) }
    add("MVP 次数" to "${recent.mvpCount} 次")
    add("场均积分" to formatScoreWithUnit(recent.avgScore, scoreUseWan))
    recent.avgCoin?.let { add("场均金币" to formatCompact(it)) }
    recent.tagCount?.let { add("尽力/带飞局数" to "$it 局") }
    recent.avgKills?.let { add("场均击杀" to "$it") }
    recent.winCount?.let { add("胜场" to "$it / ${recent.sampleCount}") }
}

/** 第三条活动下面那条「更多」。 */
@Composable
private fun MoreActivitiesRow(
    total: Int,
    onClick: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.defaultColors(color = Color.Transparent),
        pressFeedbackType = PressFeedbackType.Sink,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "更多活动",
                modifier = Modifier.weight(1f),
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.primary,
            )
            Text(
                text = "共 $total 场",
                fontSize = 13.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Icon(
                imageVector = MiuixIcons.Symbol.ChevronForward.imageVector,
                contentDescription = null,
                modifier = Modifier.padding(start = 6.dp).size(16.dp),
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

/**
 * 顶部状态区。窄屏：左侧凭证卡占方形，右侧两个数据卡等分；
 * 宽屏（>=600dp）三张卡横排等高。
 */
@Composable
private fun StatusGrid(
    status: CookieStatus,
    mode: OverviewMode,
    modeCount: Int,
    /**
     * 今日机甲战局数。只有在 [mode] 是 [OverviewMode.MECHA_TODAY] 时才用得上；
     * null = 还没问到（不是 0）。
     */
    mechaTodayCount: Int?,
    playtimeSec: Long,
    verifying: Boolean,
    onOpenAccountDetail: () -> Unit,
    onModeChange: (OverviewMode) -> Unit,
    onlineCard: OnlineCardContent,
    smallGoal: SmallGoal?,
    huntEntries: List<MapStatEntry>,
    onSelectOnlineCard: (OnlineCardContent) -> Unit,
) {
    val modeMenuState = rememberGlassMenuState()
    val dismissModeMenu = remember(modeMenuState) { modeMenuState::dismiss }
    var modeAnchorBounds by remember { mutableStateOf(Rect.Zero) }
    val modeBackdrop = LocalPageBackdrop.current
    val modeEntries = remember(mode, onModeChange) {
        listOf(
            DropdownEntry(
                items = OverviewMode.entries.map { candidate ->
                    DropdownItem(
                        text = candidate.label,
                        selected = candidate == mode,
                        onClick = { onModeChange(candidate) },
                    )
                },
            ),
        )
    }
    // 0.9.5 的 Glass 列表弹层：经根宿主渲染，锚在下面那张「总局数」卡片上
    // （对齐沿用原来的右缘/下方展开；左上对齐读起来更顺，卡片在左半栏）。
    GlassMenuLayer(modeMenuState) {
        GlassPopup(
            show = modeMenuState.isOpen,
            onDismissRequest = dismissModeMenu,
            anchorBounds = modeAnchorBounds,
            backdrop = modeBackdrop,
            horizontalAlignment = Alignment.Start,
        ) {
            GlassPopupMenuItems(entries = modeEntries, dismiss = dismissModeMenu)
        }
    }

    // 「在线时长」卡的下拉菜单：切换展示内容（在线时长 / 小目标），锚在同一张卡下方。
    val onlineMenuState = rememberGlassMenuState()
    val dismissOnlineMenu = remember(onlineMenuState) { onlineMenuState::dismiss }
    var onlineAnchorBounds by remember { mutableStateOf(Rect.Zero) }
    val onlineEntries = remember(onlineCard, onSelectOnlineCard) {
        listOf(
            DropdownEntry(
                items = OnlineCardContent.entries.map { candidate ->
                    DropdownItem(
                        text = candidate.label,
                        selected = candidate == onlineCard,
                        onClick = { onSelectOnlineCard(candidate) },
                    )
                },
            ),
        )
    }
    GlassMenuLayer(onlineMenuState) {
        GlassPopup(
            show = onlineMenuState.isOpen,
            onDismissRequest = dismissOnlineMenu,
            anchorBounds = onlineAnchorBounds,
            backdrop = modeBackdrop,
            horizontalAlignment = Alignment.Start,
        ) {
            GlassPopupMenuItems(entries = onlineEntries, dismiss = dismissOnlineMenu)
        }
    }

    val height = 168.dp
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(height),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        CookieStatusCard(
            status = status,
            verifying = verifying,
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            onClick = onOpenAccountDetail,
        )
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // 模式卡片（点击弹 GlassPopup 切「总局数」的口径）。
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                // 「今日机甲战」那一格是另一种口径：标题不带「总局数」，
                // 值写成 `n / [MECHA_TODAY_GOAL] 场`（分母只认那个常量，别在这里另写数字），
                // 并按有没有达标变色
                val mechaToday = mode == OverviewMode.MECHA_TODAY
                StatCard(
                    title = if (mechaToday) mode.label else "${mode.label}总局数",
                    value = if (mechaToday) {
                        "${mechaTodayCount ?: "—"} / $MECHA_TODAY_GOAL 场"
                    } else {
                        "$modeCount 场"
                    },
                    valueColor = if (mechaToday && mechaTodayCount != null) {
                        mechaTodayColor(mechaTodayCount)
                    } else {
                        MiuixTheme.colorScheme.onSurface
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .onGloballyPositioned { modeAnchorBounds = it.boundsInWindow() },
                    onClick = { modeMenuState.open() },
                )
            }
            val showingGoal = onlineCard == OnlineCardContent.SMALL_GOAL
            val goal = smallGoal.takeIf { showingGoal }
            val goalEntry = goal?.let { g -> huntEntries.firstOrNull { it.mapId == g.mapId } }
            val goalCurrent: Int? = if (goal != null && goalEntry != null) {
                when (goal.type) {
                    // 官方口径 total 就是通关数；本地兜底那份 total 是场次（含没打完），要取 win
                    SmallGoalType.CLEARS -> if (goalEntry.official) goalEntry.total else goalEntry.win
                    SmallGoalType.SCORE -> goalEntry.huntScore()
                }
            } else {
                null
            }
            val goalAchieved = goal != null && goalCurrent != null && goalCurrent >= goal.target
            StatCard(
                title = when {
                    showingGoal && goal != null -> "小目标：${mapNameOf(goal.mapId)}"
                    showingGoal -> "小目标：未设置"
                    else -> "在线时长"
                },
                value = when {
                    !showingGoal -> formatPlaytime(playtimeSec)
                    goal == null -> "—"
                    goalCurrent == null -> "— / ${goal.target} ${goal.type.unit}"
                    else -> "$goalCurrent / ${goal.target} ${goal.type.unit}"
                },
                valueColor = when {
                    !showingGoal -> MiuixTheme.colorScheme.onSurface
                    goal == null || goalCurrent == null ->
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    else -> goalProgressColor(goalAchieved)
                },
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .onGloballyPositioned { onlineAnchorBounds = it.boundsInWindow() },
                onClick = { onlineMenuState.open() },
            )
        }
    }
}

/**
 * 「今日机甲战」那个数的颜色：**没够 [MECHA_TODAY_GOAL] 场是红，够了是绿**。
 *
 * 红直接用主题的 `error`（它就是"没达标 / 有问题"那一档）；
 * 绿只能自己给 —— Miuix 没有"达标"这个语义色，而 `primary` 是蓝的。
 * ⚠️ 绿分深浅两套：深色模式下暗绿压在灰卡上读不出来，浅色模式下亮绿又会糊成一片。
 */
@Composable
private fun mechaTodayColor(count: Int): Color =
    goalProgressColor(count >= MECHA_TODAY_GOAL)

/** 达标 / 未达标的统一配色：未达成为主题红，达成为绿（深色用亮绿、浅色用暗绿）。 */
@Composable
private fun goalProgressColor(achieved: Boolean): Color {
    if (!achieved) return MiuixTheme.colorScheme.error
    return if (isInDarkTheme()) Color(0xFF4CD964) else Color(0xFF1E8E3E)
}

/**
 * 凭证状态卡。版式照 HyperIsland 概览页的 `StatusCard`：
 * 左上大号加粗状态文案 + 下方一行说明小字，右下角压一个被裁掉一角的半透明状态符号。
 *
 * 文案顺序和 HyperIsland 相反（它下面是版本号，我们下面是"Cookie 状态"）——
 * 一眼要看的是"现在能不能用"，所以状态文案拿最大字号。
 */
@Composable
private fun CookieStatusCard(
    status: CookieStatus,
    verifying: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val (foreground, background, textColor) = cookieStatusColors(status)
    Card(
        modifier = modifier,
        colors = CardDefaults.defaultColors(color = background),
        pressFeedbackType = PressFeedbackType.Tilt,
        onClick = onClick,
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // 大号符号故意超出卡片边界：只露出右下角一块，和 HyperIsland 一样
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .offset(27.dp, 31.dp),
                contentAlignment = Alignment.BottomEnd,
            ) {
                Icon(
                    modifier = Modifier.size(110.dp),
                    painter = statusGlyphPainter(status.glyph),
                    contentDescription = null,
                    tint = foreground.copy(alpha = 0.78f),
                )
            }
            Column(modifier = Modifier.fillMaxSize().padding(16.dp)) {
                Text(
                    // 只显示状态本身，**不把 loading 翻译成「同步中」**：
                    // 刷新期间卡片会被那层「同步中」遮罩盖住（见 [verifying]），
                    // 底下再改一次文案等于同一件事说两遍，而且遮罩是半透明的——
                    // 「已识别」会透出来一半，看着像两个字叠在一起。
                    text = status.label,
                    // 「已导入json」六个字在半屏宽的卡里 24sp 会顶出去，长文案降一档
                    fontSize = if (status.label.length >= 6) 22.sp else 26.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = textColor,
                )
                Text(
                    text = "Cookie 状态",
                    modifier = Modifier.padding(top = 2.dp),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = textColor,
                )
            }
            if (verifying) {
                SyncingScrim()
            }
        }
    }
}

/**
 * 「同步中」遮罩：半透明中性灰铺满整张卡，中间竖排一行文字 + 一个转圈。
 *
 * 用在冷启动那一下——卡片显示的是**上次缓存下来的状态**（比如「已识别」），
 * 但这一轮的凭证还没被服务端确认过，直接显示等于拿旧结论冒充新结论。
 * 盖一层灰 + 转圈，确认完了（成功或失败都算）由 ViewModel 把
 * `cookieVerifying` 置回 false，遮罩自己消失，状态该改成什么就改成什么。
 *
 * 用中性灰而不是主题色：卡片本身可能是绿 / 红 / 黄任意一种，
 * 只有不含色相的灰才能在任何一张上都读作"暂时不可用"。
 */
@Composable
private fun SyncingScrim() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SYNCING_SCRIM_COLOR),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "同步中",
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = Color.White,
            )
            CircularProgressIndicator(
                modifier = Modifier.padding(top = 10.dp),
                // 不传 progress：不确定进度的转圈，同步多久是服务端说了算的
                progress = null,
                size = 26.dp,
                strokeWidth = 3.dp,
                colors = ProgressIndicatorDefaults.progressIndicatorColors(
                    foregroundColor = Color.White,
                    backgroundColor = Color.White.copy(alpha = 0.28f),
                ),
            )
        }
    }
}

/** 遮罩底色：80% 不透明的中性灰。再淡就压不住红卡，再浓就看不见底下是什么状态了。 */
private val SYNCING_SCRIM_COLOR = Color(0xCC545454)

/**
 * 凭证状态配色。取自 HyperIsland 概览页的同一组值：
 * 绿=正常、红=未输入、浅黄=过期、琥珀黄=已导入json，深色模式下换一组更沉的底色。
 *
 * 「已导入json」用琥珀而不是和「过期」共用浅黄：两者都表示"拿不到服务端数据"，
 * 但过期是要用户去重新抓 cookie 的告警，导入是用户自己选的状态，不该长得一样。
 *
 * 第三项是卡片文案色。HyperIsland 在浅色底上直接用 `0xFF101010` 纯黑，
 * 但我们深色模式的卡片底色是压暗的，黑字会糊成一片，所以深色下退成状态色本身。
 */
@Composable
private fun cookieStatusColors(status: CookieStatus): Triple<Color, Color, Color> {
    val dark = isInDarkTheme()
    val (foreground, background) = when (status) {
        CookieStatus.OK -> if (dark) {
            Color(0xFF36D167) to Color(0xFF14331F)
        } else {
            Color(0xFF0E7A33) to Color(0xFFDFFAE4)
        }

        CookieStatus.EXPIRED -> if (dark) {
            Color(0xFFFFD978) to Color(0xFF3A2D12)
        } else {
            Color(0xFF704D00) to Color(0xFFFFF3D6)
        }

        CookieStatus.IMPORTED_JSON -> if (dark) {
            Color(0xFFFFB13D) to Color(0xFF3A2708)
        } else {
            Color(0xFF8A5300) to Color(0xFFFFEDCE)
        }

        CookieStatus.MISSING -> if (dark) {
            Color(0xFFFF5A52) to Color(0xFF3A1A18)
        } else {
            Color(0xFFB3261E) to Color(0xFFFFE5E3)
        }
    }
    return Triple(foreground, background, if (dark) foreground else Color(0xFF101010))
}

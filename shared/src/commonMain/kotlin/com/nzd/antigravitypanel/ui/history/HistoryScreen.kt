package com.nzd.antigravitypanel.ui.history

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nzd.antigravitypanel.data.db.MatchEntity
import com.nzd.antigravitypanel.data.remote.dto.GameConfigDto
import com.nzd.antigravitypanel.data.settings.ScoreUnitTarget
import com.nzd.antigravitypanel.data.settings.UserSettings
import com.nzd.antigravitypanel.domain.GameMode
import com.nzd.antigravitypanel.domain.MatchTag
import com.nzd.antigravitypanel.domain.difficultyDisplayNameOf
import com.nzd.antigravitypanel.domain.mapNameOf
import com.nzd.antigravitypanel.domain.modeOf
import com.nzd.antigravitypanel.ui.component.CardCornerRadius
import com.nzd.antigravitypanel.ui.component.GlassMenuLayer
import com.nzd.antigravitypanel.ui.component.LocalPageBackdrop
import com.nzd.antigravitypanel.ui.component.rememberGlassMenuState
import top.yukonga.miuix.kmp.glass.GlassPopup
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import com.nzd.antigravitypanel.ui.format.formatDateTimeShort
import com.nzd.antigravitypanel.ui.format.formatDuration
import com.nzd.antigravitypanel.ui.format.formatScoreWithUnit
import kotlinx.coroutines.flow.distinctUntilChanged
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.Text
// 图标直接用 extended 包里的顶层属性：MiuixIcons 聚合对象只收了一部分常用图标，
// Pin / FavoritesFill 这些不在里面，写 MiuixIcons.Symbol.Pin.imageVector 会 unresolved。
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.FavoritesFill
import top.yukonga.miuix.kmp.icon.symbol.ListView
import top.yukonga.miuix.kmp.icon.symbol.Pin
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import com.nzd.antigravitypanel.ui.component.imageVector

/**
 * 历史战绩。单列列表 + 触底加载更多，滚动手感照 miuix uitest 的
 * `OverscrollLoadMorePage`：不额外挂 overScrollModifier，靠 Miuix 自带的
 * `LocalOverscrollFactory` 出回弹。
 *
 * 置顶 / 收藏走长按——列表行上再塞两个图标按钮会把行高顶起来，
 * 而且误触率高。
 */
@Composable
fun HistoryScreen(
    viewModel: HistoryViewModel,
    config: GameConfigDto,
    pinned: Set<String>,
    favorite: Set<String>,
    /**
     * 设置对象（不是读好的值）：这一页在 pager 的 `remember` 闭包里，
     * 传值进来会钉死在第一帧。积分单位要能随设置立刻变。
     */
    userSettings: UserSettings,
    onOpenDetail: (String) -> Unit,
    modifier: Modifier = Modifier,
    /** Scaffold 给的顶栏 / 底栏高度，只进 contentPadding，不裁掉内容区域。 */
    insets: PaddingValues = PaddingValues(0.dp),
) {
    val items by viewModel.items.collectAsState()
    val hasMore by viewModel.hasMore.collectAsState()
    val filter by viewModel.filter.collectAsState()
    // 实力局 / 带飞局。没有 Boss 口径缓存的局不在 map 里，那一行就不画角标
    val tags by viewModel.tags.collectAsState()
    // 行尾那个积分要不要折成万（设置 → 外观 → 积分显示单位）
    val scoreWanTargets by userSettings.scoreWanTargets.collectAsState()
    val scoreUseWan = ScoreUnitTarget.HISTORY in scoreWanTargets
    val listState = rememberLazyListState()
    var longPressed by remember { mutableStateOf<MatchEntity?>(null) }
    var longPressBounds by remember { mutableStateOf(Rect.Zero) }
    val longPressMenu = rememberGlassMenuState()
    val dismissLongPressMenu = remember(longPressMenu) { longPressMenu::dismiss }
    val pageBackdrop = LocalPageBackdrop.current

    LaunchedEffect(listState) {
        snapshotFlow {
            val info = listState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: -1
            lastVisible >= 0 && lastVisible >= info.totalItemsCount - 3
        }
            .distinctUntilChanged()
            .collect { nearEnd -> if (nearEnd && hasMore) viewModel.loadMore() }
    }

    if (items.isEmpty()) {
        // 空态也要能吃掉外层给的 modifier（页面级 padding），否则会顶到顶栏下面
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            HistoryEmpty(
                filtered = !filter.isEmpty,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        }
        return
    }

    // 长按那一行的玻璃菜单（置顶 / 收藏）。弹层经根宿主整屏渲染，锚点是按下那一行的
    // 窗口坐标；collapseOnSelection = false —— 两项可以连着改，关掉靠点周围空白。
    GlassMenuLayer(longPressMenu) {
        val target = longPressed
        GlassPopup(
            show = longPressMenu.isOpen && target != null,
            onDismissRequest = dismissLongPressMenu,
            anchorBounds = longPressBounds,
            backdrop = pageBackdrop,
            horizontalAlignment = Alignment.Start,
        ) {
            if (target != null) {
                GlassPopupItem(
                    text = "置顶",
                    summary = "置顶的对局排在列表最前",
                    selected = target.roomId in pinned,
                    onClick = { viewModel.togglePin(target.roomId) },
                )
                GlassPopupItem(
                    text = "收藏",
                    summary = "可用“仅显示收藏”快速筛出",
                    selected = target.roomId in favorite,
                    onClick = { viewModel.toggleFavorite(target.roomId) },
                )
            }
        }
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
            top = 12.dp + insets.calculateTopPadding(),
            end = 12.dp,
            bottom = 12.dp + insets.calculateBottomPadding(),
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        items(items = items, key = { it.roomId }) { match ->
            MatchRow(
                match = match,
                config = config,
                tag = tags[match.roomId],
                scoreUseWan = scoreUseWan,
                pinned = match.roomId in pinned,
                favorite = match.roomId in favorite,
                onClick = { onOpenDetail(match.roomId) },
                onLongPress = { bounds ->
                    longPressed = match
                    longPressBounds = bounds
                    longPressMenu.open()
                },
            )
        }
        if (hasMore) {
            item(key = "loading") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 14.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    InfiniteProgressIndicator(size = 20.dp)
                    Text(
                        text = "加载更多…",
                        modifier = Modifier.padding(start = 8.dp),
                        fontSize = 13.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
        }
    }

}

/**
 * MVP 角标的红。写死不跟主题：这是"荣誉标记"而不是状态色，
 * 而且白字压在上面要保对比度——主题的 error 色在深色模式下会偏亮。
 */
private val MvpBadgeRed = Color(0xFFE23C3C)

/**
 * 单条战绩。三行：状态行（胜负 + 模式 + MVP 角标 + 置顶/收藏图标）、地图-难度、底部时间与积分。
 *
 * 置顶/收藏从文字角标改成图标：原来那两个 " 置顶" " 收藏" 是往同一行里塞字，
 * 图名一长就被挤到换行；图标不占宽度，靠行尾对齐，扫列表时反而更显眼。
 * 长按菜单仍然是唯一的开关入口（行内放按钮误触率高），图标只表示当前状态。
 */
@Composable
private fun MatchRow(
    match: MatchEntity,
    config: GameConfigDto,
    tag: MatchTag?,
    /** 积分显示成万还是完整数字（设置里的「积分显示单位」）。 */
    scoreUseWan: Boolean,
    pinned: Boolean,
    favorite: Boolean,
    onClick: () -> Unit,
    onLongPress: (Rect) -> Unit,
) {
    val mode = modeOf(match.mapId)
    // ⚠️ 机甲战**没有胜负这回事**：官方给的是名次，打完了就是第 n 名，
    // 照猎场那套标「失败」是错的（一局十个人，只有第一名叫赢，其余九个全挂红字）。
    // 没打完的（中途退出）服务端 Rank 是 0，那种情况单独给一句结论。
    val mecha = mode == GameMode.MECHA
    val winColor = when {
        mecha && !match.finished -> MiuixTheme.colorScheme.error
        mecha -> MiuixTheme.colorScheme.primary
        match.isWin && match.finished -> MiuixTheme.colorScheme.primary
        else -> MiuixTheme.colorScheme.error
    }
    val resultText = when {
        mecha && !match.finished -> "中途退出"
        mecha -> match.rankValue.takeIf { it > 0 }?.let { "第${it}名" } ?: "已完成"
        !match.finished -> "未通关"
        match.isWin -> "胜利"
        else -> "失败"
    }
    val accent = MiuixTheme.colorScheme.primary
    var rowBounds by remember { mutableStateOf(Rect.Zero) }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { rowBounds = it.boundsInWindow() },
        cornerRadius = CardCornerRadius,
        colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainer),
        pressFeedbackType = PressFeedbackType.Sink,
        onClick = onClick,
        onLongPress = { onLongPress(rowBounds) },
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 圆点 + 结果词：色块比纯文字更容易在长列表里定位胜负
                Box(
                    modifier = Modifier
                        .padding(end = 6.dp)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(winColor),
                )
                Text(
                    text = resultText,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = winColor,
                )
                Text(
                    text = " · ${mode.label}",
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                // 实力局 / 带飞局：和结果词同一行、紧跟在模式后面。
                // 放这一行是因为它们和 MVP 一样是"这局打得怎么样"的结论，
                // 摆到底部那行时间旁边会被当成又一个统计数字。
                if (tag != null) {
                    MatchTagBadge(tag = tag, modifier = Modifier.padding(start = 6.dp))
                }
                Box(modifier = Modifier.weight(1f))
                if (pinned) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.Pin.imageVector,
                        contentDescription = "已置顶",
                        tint = accent,
                    )
                }
                if (favorite) {
                    Icon(
                        imageVector = MiuixIcons.Symbol.FavoritesFill.imageVector,
                        contentDescription = "已收藏",
                        tint = accent,
                    )
                }
                // 官方的 Rank 字段就是名次，1 = 本局 MVP。
                // 没打完的局 Rank 是空串（解析成 0），所以要带上 finished 判断。
                if (match.finished && match.rankValue == 1) {
                    MvpBadge(modifier = Modifier.padding(start = 4.dp))
                }
            }

            val difficulty = difficultyDisplayNameOf(match.subModeType, config)
            Text(
                text = mapNameOf(match.mapId, config) +
                    (difficulty?.let { "-$it" } ?: ""),
                modifier = Modifier.padding(top = 2.dp),
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = formatDateTimeShort(match.eventTime),
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Text(
                    text = " · ${formatDuration(match.duration)}",
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Box(modifier = Modifier.weight(1f))
                Text(
                    text = formatScoreWithUnit(match.score, scoreUseWan),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

/**
 * 实力局：黄底棕字。
 *
 * 写死不跟主题（和 [MvpBadgeRed] 一个道理）：这是"荣誉标记"不是状态色，
 * 而且底色要够亮才像标签，主题色在深色模式下压不住文字。
 * 棕字而不是黑字：纯黑压在饱和的黄上会有摩尔纹似的边缘。
 */
private val StrongBg = Color(0xFFFFD54A)
private val StrongText = Color(0xFF5C3A05)

/** 带飞局：紫底白字。紫色比实力局那档更"高一档"，白字在它上面对比度也够。 */
private val CarryBg = Color(0xFF7C4DFF)
private val CarryText = Color.White

/**
 * 实力局 / 带飞局角标。
 *
 * 和 MVP 角标同一套写法（[CircleShape] 裁出胶囊），区别只在配色 —— 三个角标
 * 并排出现时形状一致才不会显得是三种不同的东西。
 */
@Composable
private fun MatchTagBadge(
    tag: MatchTag,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(if (tag == MatchTag.CARRY) CarryBg else StrongBg)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = tag.label,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = if (tag == MatchTag.CARRY) CarryText else StrongText,
        )
    }
}

/**
 * MVP 角标：红色胶囊 + 白字。
 *
 * 用 [CircleShape] 而不是圆角矩形：高度就一行字高，全圆角裁出来正好是胶囊形，
 * 不用去凑"半径 = 高度一半"这种会随字号漂移的数。
 */
@Composable
private fun MvpBadge(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(MvpBadgeRed)
            .padding(horizontal = 6.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "MVP",
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
    }
}

/**
 * 空列表。比一行灰字多给一句"接下来该做什么"——
 * 只说"没有对局"的话，用户分不清是没同步还是筛选太窄。
 */
@Composable
private fun HistoryEmpty(
    filtered: Boolean,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = CardCornerRadius,
        colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainer),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = MiuixIcons.Symbol.ListView.imageVector,
                contentDescription = null,
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Text(
                text = if (filtered) "没有符合筛选条件的对局" else "本地还没有对局",
                modifier = Modifier.padding(top = 10.dp),
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Text(
                text = if (filtered) {
                    "放宽顶栏筛选，或点右上角图标重置条件"
                } else {
                    "填入 Cookie 后会自动累积"
                },
                modifier = Modifier.padding(top = 4.dp),
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

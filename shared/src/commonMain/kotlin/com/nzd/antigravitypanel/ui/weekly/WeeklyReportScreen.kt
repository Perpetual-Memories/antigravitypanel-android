package com.nzd.antigravitypanel.ui.weekly

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.nzd.antigravitypanel.data.remote.dto.WeeklyEasterEggDto
import com.nzd.antigravitypanel.data.remote.dto.WeeklyFragmentDto
import com.nzd.antigravitypanel.data.remote.dto.WeeklyHuntDto
import com.nzd.antigravitypanel.data.remote.dto.WeeklyItemInfoDto
import com.nzd.antigravitypanel.data.remote.dto.WeeklyLegendDropDto
import com.nzd.antigravitypanel.data.remote.dto.WeeklyOverviewDto
import com.nzd.antigravitypanel.data.remote.dto.WeeklyPartnerDto
import com.nzd.antigravitypanel.data.remote.dto.WeeklyTowerDto
import com.nzd.antigravitypanel.data.remote.dto.WeeklyTrapDto
import com.nzd.antigravitypanel.data.remote.dto.WeeklyWeaponDto
import com.nzd.antigravitypanel.data.remote.dto.weeklyModeLabel
import com.nzd.antigravitypanel.domain.formatWeeklyDuration
import com.nzd.antigravitypanel.domain.formatWeeklyHours
import com.nzd.antigravitypanel.ui.component.glassProgressSpec
import com.nzd.antigravitypanel.ui.component.ActionRow
import com.nzd.antigravitypanel.ui.format.formatPercent
import com.nzd.antigravitypanel.ui.component.BarBackdropContent
import com.nzd.antigravitypanel.ui.component.BarBlurHost
import com.nzd.antigravitypanel.ui.component.HintBlock
import com.nzd.antigravitypanel.ui.component.InfoGrid
import com.nzd.antigravitypanel.ui.component.mapArtPainter
import com.nzd.antigravitypanel.ui.component.weeklyChestPainter
import kotlinx.coroutines.flow.distinctUntilChanged
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.LocalOverScrollState
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import com.nzd.antigravitypanel.ui.component.GlassBackButton
import com.nzd.antigravitypanel.ui.component.LocalPageBackdrop
import com.nzd.antigravitypanel.ui.component.rememberTopBarOverlap
import com.nzd.antigravitypanel.ui.component.overScrollTopAppBar

/** 卡片之间的竖向间距（SmallTitle 自带一点上边距，这里只补差额）。 */
private val SectionGap = 8.dp

/** 返回键玻璃的显形阈值，和别的二级页一致。 */
private val BackGlassTrigger = 10.dp

/**
 * 周报（概览 / 收获 / 猎场 / 塔防 / 最佳搭档）。
 *
 * 版式对齐小程序里那个 H5 的信息层级，但不照搬它那张 750px 宽的竖版长图 ——
 * 原生页面里同一条信息用指标网格 + 一块地图摘要就够。
 *
 * 各块独立：哪块没拉到就只让那块显示空态，不整页报错
 * （见 [WeeklyReportViewModel] 的 allSettled 语义）。
 *
 * @param partition 玩家分区（`QQ区` / `微信区`）。页头第二行就是它 ——
 *   周报是按周切的，区间已经写在顶栏标题里了（「第 44 周周报」），
 *   那块位置用来告诉用户"这是哪个分区的号"更有信息量。
 */
@Composable
fun WeeklyReportScreen(
    viewModel: WeeklyReportViewModel,
    partition: String,
    onBack: () -> Unit,
    liquidGlassEnabled: Boolean = true,
) {
    val state by viewModel.state.collectAsState()

    val scrollBehavior = MiuixScrollBehavior()
    val listState = rememberLazyListState()
    val topBarOverlap by rememberTopBarOverlap(listState, scrollBehavior)
    // 和掉落记录页同一条路：直接读列表自己的滚动位置，不走 contentOffset
    val backGlassProgress = rememberBackGlassProgress(listState)

    // 每次进来都重拉。周报一周只变一次，但"哪一刻变"由服务端跑批决定，
    // 本地不做过期缓存 —— 省这两个请求换来"周一早上看见的还是上周"不值
    LaunchedEffect(Unit) {
        viewModel.load(force = true)
    }

    BarBlurHost(enabled = liquidGlassEnabled) {
        val pageBackdrop = LocalPageBackdrop.current
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                GlassTopAppBar(
                    title = state.period.title,
                    isContentScrolled = topBarOverlap,
                    backdrop = pageBackdrop,
                    progressiveBlur = pageBackdrop != null,
                    expandable = false,
                    scrollBehavior = scrollBehavior,
                    navigationIcon = { GlassBackButton(onBack = onBack) },
                )
            },
        ) { innerPadding ->
            BarBackdropContent(modifier = Modifier.fillMaxSize()) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .overScrollTopAppBar(scrollBehavior)
                        // 顶栏磨砂和折叠读的是这份滚动行为；返回键玻璃另走
                        // [rememberBackGlassProgress]（见文件末尾那段说明），两条互不影响
                        .nestedScroll(scrollBehavior.nestedScrollConnection)
                        .scrollEndHaptic(),
                    contentPadding = PaddingValues(
                        start = 12.dp,
                        top = 12.dp + innerPadding.calculateTopPadding(),
                        end = 12.dp,
                        bottom = 12.dp + innerPadding.calculateBottomPadding(),
                    ),
                    verticalArrangement = Arrangement.spacedBy(SectionGap),
                ) {
                    item(key = "header") { ReportHeader(state, partition) }

                    val nothingLoaded = state.overview == null && state.itemInfo == null &&
                        state.hunt == null && state.tower == null &&
                        state.keyword == null && state.partner == null
                    when {
                        // 三块全失败：屏上确实什么都没有，报错是唯一有意义的内容
                        state.error != null && nothingLoaded -> item(key = "error") {
                            Column {
                                HintBlock(text = "周报没拉到：${state.error}")
                                ActionRow(
                                    title = "重新拉取",
                                    summary = "确认凭证还有效，或稍后再试",
                                    onClick = { viewModel.load(force = true) },
                                )
                            }
                        }

                        // ⚠️ 判据用 `!loaded` 而不是 `loading`：`load()` 是进页面后由
                        // LaunchedEffect 发起的，第一帧里 loading 还是 false。
                        // 拿它当判据会先闪一帧「上周没有对局数据」再跳成数字。
                        !state.loaded -> item(key = "loading") {
                            HintBlock(text = "正在获取上周周报…")
                        }

                        state.noGames -> item(key = "nodata") {
                            HintBlock(text = "上周没有对局数据，无法生成周报")
                        }

                        else -> {
                            item(key = "overview") {
                                Column {
                                    SmallTitle(text = "数据概览")
                                    WeeklyCard { OverviewBody(state.overview) }
                                }
                            }
                            item(key = "items") {
                                Column {
                                    SmallTitle(text = "本周收获")
                                    WeeklyCard {
                                        ItemInfoBody(
                                            info = state.itemInfo,
                                            eggs = state.keyword?.easter_eggs.orEmpty(),
                                        )
                                    }
                                }
                            }
                            item(key = "hunt") {
                                Column {
                                    SmallTitle(text = "猎场")
                                    WeeklyCard { HuntBody(state.hunt) }
                                }
                            }
                            item(key = "tower") {
                                Column {
                                    SmallTitle(text = "塔防")
                                    WeeklyCard { TowerBody(state.tower) }
                                }
                            }
                            // 搭档那块只在真有一起打过本的人时才摆：
                            // 服务端回 `data: null` 和"拉失败"在这里是同一个 null，
                            // 两种情况都不该占一格标题
                            state.partner?.takeIf { it.gameCountWithPartner > 0 }?.let { partner ->
                                item(key = "partner") {
                                    Column {
                                        SmallTitle(text = "最佳搭档")
                                        WeeklyCard { PartnerBody(partner) }
                                    }
                                }
                            }
                        }
                    }

                    // 已经有数据、这一轮在刷新：只在末尾提示一句，别把内容换成骨架
                    if (state.loading && state.loaded) {
                        item(key = "refreshing") { HintBlock(text = "正在刷新…") }
                    }
                }
            }
        }
    }
}

/**
 * 页头：头像（缓慢匀速旋转）+ 昵称 + 分区 + 本周关键词。
 *
 * 关键词原来在概览卡最后一行，挪到这里是因为它是"整周的一句话总结"，
 * 和昵称是同一层级的信息；留在概览里得滚到卡片底部才看得见。
 *
 * 区间不再写在这里 —— 顶栏标题已经是「第 44 周周报」，那两行位置腾给分区，
 * 让用户一眼确认现在是哪个区的号在出数。
 */
@Composable
private fun ReportHeader(state: WeeklyReportViewModel.State, partition: String) {
    val keyword = state.keyword?.keyword.orEmpty()
    WeeklyCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RotatingAvatar(url = state.overview?.displayAvatar.orEmpty())
            Column(
                modifier = Modifier
                    .padding(start = 12.dp)
                    .weight(1f),
            ) {
                Text(
                    text = state.overview?.displayNickname?.takeIf { it.isNotBlank() } ?: "逆行者",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = partition.ifBlank { "未识别分区" },
                    modifier = Modifier.padding(top = 2.dp),
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            if (keyword.isNotBlank()) {
                Column(
                    modifier = Modifier.padding(start = 8.dp),
                    horizontalAlignment = Alignment.End,
                ) {
                    Text(
                        text = "本周关键词",
                        fontSize = 11.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                    Text(
                        text = keyword,
                        modifier = Modifier.padding(top = 2.dp),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.primary,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/**
 * 会缓慢自转的头像。
 *
 * 10 秒一圈、线性缓动：再快就读成"加载中"的 spinner 了，这里是装饰，
 * 匀速才不抢注意力。原来是 20 秒，转得太慢，一屏看好几秒都看不出在动。
 *
 * ⚠️ 角度在 `graphicsLayer` 的 lambda 里读（绘制期），不是在组合里读成 val ——
 * 后者会让这一块每帧重组一次，白白烧掉 60fps。
 */
@Composable
private fun RotatingAvatar(url: String) {
    val transition = rememberInfiniteTransition(label = "weekly-avatar")
    val angle = transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 10_000, easing = LinearEasing),
        ),
        label = "weekly-avatar-angle",
    )
    Box(
        modifier = Modifier
            .size(52.dp)
            .clip(CircleShape)
            .background(MiuixTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (url.isNotBlank()) {
            AsyncImage(
                model = url,
                contentDescription = null,
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { rotationZ = angle.value },
                contentScale = ContentScale.Crop,
            )
        } else {
            Text(
                text = "逆",
                fontSize = 16.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

/**
 * 概览。两行：
 * - 第一行：游戏时长 ｜ 赛季等级（`137 → 155 +18`，终点字号更大）
 * - 第二行：猎场 ｜ 塔防 ｜ 排位赛
 *
 * 没用 [InfoGrid]：赛季等级要在一个格子里排三种字号，网格组件给不了。
 */
@Composable
private fun OverviewBody(overview: WeeklyOverviewDto?) {
    if (overview == null) {
        HintBlock(text = "概览没拉到")
        return
    }
    Row(modifier = Modifier.fillMaxWidth()) {
        MetricColumn(
            label = "游戏时长",
            value = formatWeeklyHours(overview.onlineTime),
            modifier = Modifier.weight(1f),
        )
        SeasonLevelColumn(
            start = overview.seasonStartLevel,
            end = overview.seasonEndLevel,
            modifier = Modifier.weight(1f),
        )
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 14.dp),
    ) {
        MetricColumn("猎场", "${overview.huntGameCount} 场", Modifier.weight(1f))
        MetricColumn("塔防", "${overview.towerGameCount} 场", Modifier.weight(1f))
        MetricColumn("排位赛", "${overview.rankGameCount} 场", Modifier.weight(1f))
    }
}

/** 一个「小标题 + 数字」。字号和每日简报的统计卡一致。 */
@Composable
private fun MetricColumn(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        Text(
            text = label,
            fontSize = 12.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
        )
        Text(
            text = value,
            modifier = Modifier.padding(top = 2.dp),
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 赛季等级：`137` → `155` `+18`，终点比起点大一号。
 *
 * 没起点（新号 / 字段缺失）时只画终点；两端相等时不画箭头和增量。
 */
@Composable
private fun SeasonLevelColumn(
    start: Int,
    end: Int,
    modifier: Modifier = Modifier,
) {
    val hasStart = start > 0 && start != end
    Column(modifier = modifier) {
        Text(
            text = "赛季等级",
            fontSize = 12.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
        )
        Row(
            modifier = Modifier.padding(top = 2.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            if (hasStart) {
                Text(
                    text = "$start",
                    fontSize = 17.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
                Text(
                    text = "→",
                    modifier = Modifier.padding(horizontal = 3.dp),
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            Text(
                text = if (end > 0) "$end" else "—",
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = MiuixTheme.colorScheme.onSurface,
            )
            val delta = end - start
            if (start > 0 && delta != 0) {
                Text(
                    text = if (delta > 0) "+$delta" else "$delta",
                    modifier = Modifier.padding(start = 4.dp, bottom = 3.dp),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    color = if (delta > 0) {
                        MiuixTheme.colorScheme.primary
                    } else {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary
                    },
                )
            }
        }
    }
}

/** 猎场：场次 / 通关 / 时长 + 最爱地图 + 常用主武器。 */
@Composable
private fun ColumnScope.HuntBody(hunt: WeeklyHuntDto?) {
    if (hunt == null) {
        HintBlock(text = "猎场数据没拉到")
        return
    }
    if (hunt.huntGameCount <= 0) {
        HintBlock(text = "上周没有猎场对局")
        return
    }
    InfoGrid(
        items = listOf(
            "对局" to "${hunt.huntGameCount} 场",
            "通关" to "${hunt.huntPassCount} 场",
            "时长" to formatWeeklyHours(hunt.huntOnlineTime),
        ),
        columns = 3,
    )
    hunt.favoriteMap?.let { map ->
        MapSummaryBlock(
            mapId = map.mapId,
            title = map.dungeonName.ifBlank { "未知地图" },
            titlePrefix = "最爱地图：",
            subtitle = weeklyModeLabel(map.subModeType).ifBlank { null },
            rows = listOf(
                "进入该副本" to "${map.towerTotalNum} 次",
                "该副本总耗时" to formatWeeklyHours(map.towerTotalGametime, compact = false),
                "通关该副本" to "${map.towerWinNum} 次",
                "最快通关" to formatWeeklyDuration(map.towerMinGametime),
            ),
        )
    }
    val weapons = hunt.topWeapons
    if (weapons.isNotEmpty()) {
        Text(
            text = "常用主武器",
            modifier = Modifier.padding(top = 14.dp),
            fontSize = 12.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        val maxUse = weapons.first().useTime.coerceAtLeast(1)
        weapons.forEachIndexed { index, weapon ->
            WeaponRow(
                rank = index + 1,
                weapon = weapon,
                fraction = (weapon.useTime.toFloat() / maxUse).coerceIn(0f, 1f),
            )
        }
    }
}

/** 塔防：场次 / 通关 / 时长 + 最爱地图 + 部署最多的陷阱。 */
@Composable
private fun ColumnScope.TowerBody(tower: WeeklyTowerDto?) {
    if (tower == null) {
        HintBlock(text = "塔防数据没拉到")
        return
    }
    if (tower.towerGameCount <= 0) {
        HintBlock(text = "上周没有塔防对局")
        return
    }
    InfoGrid(
        items = listOf(
            "对局" to "${tower.towerGameCount} 场",
            "通关" to "${tower.tower_win_num} 场",
            "时长" to formatWeeklyHours(tower.tower_total_gametime),
        ),
        columns = 3,
    )
    tower.favoriteMap?.let { map ->
        MapSummaryBlock(
            mapId = map.mapId,
            title = map.dungeonName.ifBlank { "未知地图" },
            titlePrefix = "最爱地图：",
            // 塔防不按难度分副本，服务端也不给 subModeType
            subtitle = null,
            rows = listOf(
                "进入该副本" to "${map.max_num_tower_total_num} 次",
                "该副本总耗时" to formatWeeklyHours(map.max_num_tower_total_gametime, compact = false),
                "通关该副本" to "${map.max_num_tower_win_num} 次",
                "最快通关" to formatWeeklyDuration(map.max_num_tower_min_gametime),
            ),
        )
    }
    if (tower.top4Traps.isNotEmpty()) {
        Text(
            text = "部署最多的陷阱",
            modifier = Modifier.padding(top = 14.dp),
            fontSize = 12.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        TrapRow(tower.top4Traps.take(4))
        // H5 的彩蛋文案：200 个陷阱塞满一个空间站
        Text(
            text = "共放置 ${tower.tower_total_placecount} 个陷阱 · 可以铺满 " +
                "${tower.tower_total_placecount / 200} 个空间站",
            modifier = Modifier.padding(top = 8.dp),
            fontSize = 11.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

/**
 * 本周收获。顺序按"一眼看到的是什么"排：
 * 1. 开箱数（一行，带宝箱图标）
 * 2. 本周彩蛋（两列）
 * 3. 欧皇时刻（一行掉落）
 * 4. 传说武器碎片进度（两列，`127→1`）
 *
 * 块与块之间只用留白分隔，不画线（分割线在这一页整体去掉了）。
 */
@Composable
private fun ColumnScope.ItemInfoBody(
    info: WeeklyItemInfoDto?,
    eggs: List<WeeklyEasterEggDto>,
) {
    if (info == null) {
        HintBlock(text = "本周收获没拉到")
        return
    }

    // 1. 开箱：图标 + 文案 + 数字
    Row(verticalAlignment = Alignment.CenterVertically) {
        Image(
            painter = weeklyChestPainter(),
            contentDescription = null,
            modifier = Modifier.size(40.dp),
        )
        Column(
            modifier = Modifier
                .padding(start = 12.dp)
                .weight(1f),
        ) {
            Text(
                text = "本周共打开钛金宝箱",
                fontSize = 12.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            Text(
                text = "${info.icount} 个",
                modifier = Modifier.padding(top = 2.dp),
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface,
            )
        }
    }

    // 2. 彩蛋：两列
    if (eggs.isNotEmpty()) {
        SectionLabel("本周彩蛋")
        // 标题和下面那几格之间要留出一道空隙：原来两者紧贴着，
        // 小标题看着像第一格的一部分。两侧再多让 4dp，和格子里原有的 end 留白配平。
        Column(
            modifier = Modifier.padding(top = 8.dp, start = 4.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            eggs.chunked(2).forEach { pair ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    pair.forEach { egg ->
                        EggCell(egg = egg, modifier = Modifier.weight(1f))
                    }
                    if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }

    // 3. 欧皇时刻
    info.legendDrops.firstOrNull()?.let { drop ->
        SectionLabel("欧皇时刻")
        LegendDropRow(drop)
    }

    // 4. 碎片：两列
    val fragments = info.fragmentProgress.take(4)
    if (fragments.isNotEmpty()) {
        SectionLabel("传说武器碎片进度")
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            fragments.chunked(2).forEach { pair ->
                Row(modifier = Modifier.fillMaxWidth()) {
                    pair.forEach { item ->
                        FragmentCell(item = item, modifier = Modifier.weight(1f))
                    }
                    if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/** 卡片内的分块小标题。只有上间距，没有分割线。 */
@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        modifier = Modifier.padding(top = 14.dp),
        fontSize = 12.sp,
        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
    )
}

/** 一条彩蛋（两列里的一格）。标题一行、说明最多两行。 */
@Composable
private fun EggCell(egg: WeeklyEasterEggDto, modifier: Modifier = Modifier) {
    Column(modifier = modifier.padding(end = 4.dp)) {
        Text(
            text = egg.title,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = egg.description,
            modifier = Modifier.padding(top = 2.dp),
            fontSize = 11.sp,
            lineHeight = 15.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 一把武器的碎片（两列里的一格）：小图标 + 名称 + `127→1`。
 *
 * 那个箭头是"周初 → 周末"，照官方 H5 的写法；不画进度条，
 * 理由见 [WeeklyFragmentDto]（累计普遍过 100，画出来永远是满格）。
 */
@Composable
private fun FragmentCell(item: WeeklyFragmentDto, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.padding(end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(MiuixTheme.colorScheme.surfaceVariant),
        ) {
            if (item.weaponPic.isNotBlank()) {
                AsyncImage(
                    model = item.weaponPic,
                    contentDescription = item.weaponName,
                    modifier = Modifier.fillMaxSize().padding(2.dp),
                    contentScale = ContentScale.Fit,
                )
            }
        }
        // weight(1f)：图标放大后文字要跟着把剩下的半行吃满，否则右半边会空一块
        Column(
            modifier = Modifier
                .padding(start = 10.dp)
                .weight(1f),
        ) {
            Text(
                text = item.weaponName.ifBlank { "未知武器" },
                fontSize = 14.sp,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "${item.startCount}→${item.endCount}",
                modifier = Modifier.padding(top = 2.dp),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
    }
}

/** 欧皇时刻：掉落物 + 地图·难度 + 掉落时间。 */
@Composable
private fun LegendDropRow(drop: WeeklyLegendDropDto) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(11.dp))
                .background(MiuixTheme.colorScheme.surfaceVariant),
        ) {
            if (drop.weaponPic.isNotBlank()) {
                AsyncImage(
                    model = drop.weaponPic,
                    contentDescription = drop.weaponName,
                    modifier = Modifier.fillMaxSize().padding(2.dp),
                    contentScale = ContentScale.Fit,
                )
            }
        }
        Column(modifier = Modifier.padding(start = 12.dp)) {
            Text(
                text = drop.weaponName.ifBlank { "未知物品" },
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Text(
                // 地图名和难度可能缺一个，缺哪段就不留分隔符
                text = listOf(drop.dungeonName, weeklyModeLabel(drop.subModeType))
                    .filter { it.isNotBlank() }
                    .joinToString(" · ")
                    .ifBlank { "未知地图" },
                modifier = Modifier.padding(top = 2.dp),
                fontSize = 11.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            if (drop.dropTime.isNotBlank()) {
                Text(
                    text = drop.dropTime,
                    modifier = Modifier.padding(top = 1.dp),
                    fontSize = 10.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    }
}

/** 最佳搭档：头像 + 昵称 + 称号 + 四个数字。 */
@Composable
private fun PartnerBody(partner: WeeklyPartnerDto) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(MiuixTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            val avatar = partner.displayAvatar
            if (avatar.isNotBlank()) {
                AsyncImage(
                    model = avatar,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Text(
                    text = "搭",
                    fontSize = 14.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
        Column(modifier = Modifier.padding(start = 12.dp)) {
            Text(
                text = partner.displayNickname.ifBlank { "神秘队友" },
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (partner.keyword.isNotBlank()) {
                Text(
                    text = partner.keyword,
                    modifier = Modifier.padding(top = 2.dp),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.primary,
                )
            }
        }
    }
    InfoGrid(
        items = listOf(
            "组队局数" to "${partner.gameCountWithPartner} 局",
            "参与你的对局" to formatPercent(partner.gameCountWithPartner, partner.gameCount),
            "组队时间" to "${partner.teamHours}H",
            "在一起刷本" to formatPercent(
                partner.gameTimeWithPartner.toInt(),
                partner.onlineTime.toInt(),
            ),
        ),
        modifier = Modifier.padding(top = 12.dp),
        columns = 2,
    )
}

/**
 * 一块地图摘要：左边地图素材，右边地图名 + 难度 + 四行小字。
 *
 * 地图素材走本地资源（[mapArtPainter]）而不是接口下发的 `icon` URL ——
 * 小程序那边要的是 750px 口径的整图，这里只要一张缩略图，本地那份足够且不额外发请求。
 */
@Composable
private fun MapSummaryBlock(
    mapId: Int,
    title: String,
    /** 地图名前面那截灰字，比如「最爱地图：」。null = 不加前缀。 */
    titlePrefix: String? = null,
    subtitle: String?,
    rows: List<Pair<String, String>>,
) {
    Row(modifier = Modifier.padding(top = 12.dp)) {
        val art = mapArtPainter(mapId)
        Box(
            modifier = Modifier
                .size(72.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MiuixTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            if (art != null) {
                Image(
                    painter = art,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Text(
                    text = title.take(1),
                    fontSize = 20.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
        Column(
            modifier = Modifier
                .padding(start = 12.dp)
                .weight(1f),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!titlePrefix.isNullOrBlank()) {
                    Text(
                        text = titlePrefix,
                        fontSize = 11.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        maxLines = 1,
                    )
                }
                Text(
                    text = title,
                    modifier = Modifier.weight(1f, fill = false),
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        modifier = Modifier.padding(start = 6.dp),
                        fontSize = 11.sp,
                        color = MiuixTheme.colorScheme.primary,
                        maxLines = 1,
                    )
                }
            }
            rows.chunked(2).forEach { pair ->
                Row(modifier = Modifier.padding(top = 6.dp)) {
                    pair.forEach { (label, value) ->
                        MiniStat(label = label, value = value, modifier = Modifier.weight(1f))
                    }
                    // 末行只有一格时补白，否则那一格会被拉成半行宽
                    if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

/** 摘要里的「小标题 + 小数字」。 */
@Composable
private fun MiniStat(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = label,
            fontSize = 10.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = value,
            modifier = Modifier.padding(top = 1.dp),
            fontSize = 13.sp,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * 一把常用武器：排名 + 图标 + 名称 + 一条**短**进度条 + 使用时长。
 *
 * 进度条固定 96dp，不再铺满整行：它只表达"前三把之间的相对多少"，
 * 拉满一行反而像在跟"某个上限"较劲。图标给到 60dp，武器皮肤才看得清；
 * 名称那一列 `weight(1f)`，把剩下的大半行吃满。
 */
@Composable
private fun WeaponRow(rank: Int, weapon: WeeklyWeaponDto, fraction: Float) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "top$rank",
            modifier = Modifier.width(30.dp),
            fontSize = 10.sp,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
        Box(
            modifier = Modifier
                .size(60.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(MiuixTheme.colorScheme.surfaceVariant),
        ) {
            if (weapon.weaponPic.isNotBlank()) {
                AsyncImage(
                    model = weapon.weaponPic,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize().padding(2.dp),
                    contentScale = ContentScale.Fit,
                )
            }
        }
        Column(
            modifier = Modifier
                .padding(start = 14.dp)
                .weight(1f),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = weapon.weaponName.ifBlank { "未知武器" },
                    modifier = Modifier.weight(1f),
                    fontSize = 15.sp,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = formatWeeklyHours(weapon.useTime),
                    modifier = Modifier.padding(start = 8.dp),
                    fontSize = 12.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
            Box(
                modifier = Modifier
                    .padding(top = 7.dp)
                    .width(96.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(MiuixTheme.colorScheme.onSurface.copy(alpha = 0.10f)),
            ) {
                // ⚠️ fillMaxWidth(fraction) 只接受 (0,1]，0 会直接抛异常；
                // 用时长恰好为 0 的那把武器（服务端偶尔给 0）给一个最小可见宽度
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction.coerceIn(0.02f, 1f))
                        .fillMaxHeight()
                        .background(MiuixTheme.colorScheme.primary),
                )
            }
        }
    }
}

/** 四个陷阱：图标 + 数量 + 名称，等宽排开。 */
@Composable
private fun TrapRow(traps: List<WeeklyTrapDto>) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        traps.forEach { trap ->
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    if (trap.icon.isNotBlank()) {
                        AsyncImage(
                            model = trap.icon,
                            contentDescription = trap.trapName,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit,
                        )
                    }
                }
                Text(
                    text = "${trap.placecount}",
                    modifier = Modifier.padding(top = 2.dp),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Text(
                    text = trap.trapName.ifBlank { "陷阱" },
                    fontSize = 10.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        // 不足 4 个时补空位，避免两三个陷阱被摊成整行宽
        repeat(4 - traps.size) { Spacer(modifier = Modifier.weight(1f)) }
    }
}

/** 卡片外壳。内边距统一 14dp，和 [InfoGrid] / `StatCard` 那套一致。 */
@Composable
private fun WeeklyCard(content: @Composable ColumnScope.() -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainer),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            content = content,
        )
    }
}

/**
 * 返回键玻璃的显隐进度：滚过 [BackGlassTrigger] 淡入，滑回顶部淡出。
 *
 * 和 `DropLogScreen` 里那份是同一个实现 —— 那一页实测过
 * `rememberTopBarGlassProgress(scrollBehavior)` 在二级页的 `SmallTopAppBar` 上不随
 * 列表滚动变化，所以这里直接读列表自己的滚动位置。
 */
@Composable
private fun rememberBackGlassProgress(listState: LazyListState): State<Float> {
    val triggerPx = with(LocalDensity.current) { BackGlassTrigger.roundToPx() }
    val overScrollState = LocalOverScrollState.current
    val progress = remember { Animatable(0f) }
    LaunchedEffect(listState, triggerPx, overScrollState) {
        snapshotFlow {
            listState.firstVisibleItemIndex > 0 ||
                listState.firstVisibleItemScrollOffset > triggerPx ||
                overScrollState.isOverScrollActive
        }
            .distinctUntilChanged()
            .collect { visible ->
                progress.animateTo(
                    targetValue = if (visible) 1f else 0f,
                    animationSpec = glassProgressSpec(visible),
                )
            }
    }
    return progress.asState()
}

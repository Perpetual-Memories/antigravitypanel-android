package com.nzd.antigravitypanel.ui.droplog

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.nzd.antigravitypanel.data.remote.dto.GoldenDropDto
import com.nzd.antigravitypanel.ui.component.glassProgressSpec
import com.nzd.antigravitypanel.ui.component.BarBackdropContent
import com.nzd.antigravitypanel.ui.component.BarBlurHost
import com.nzd.antigravitypanel.ui.component.HintBlock
import com.nzd.antigravitypanel.ui.mapdist.MapDistributionViewModel
import kotlinx.coroutines.flow.distinctUntilChanged
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTopAppBar
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.LocalOverScrollState
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import com.nzd.antigravitypanel.ui.component.GlassBackButton
import com.nzd.antigravitypanel.ui.component.LocalPageBackdrop
import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.nzd.antigravitypanel.ui.component.rememberTopBarOverlap
import com.nzd.antigravitypanel.ui.component.overScrollTopAppBar

/** 卡片高度固定：两列排布时高度不一致会一高一低，扫一眼就觉得排歪了。 */
private val DropCardHeight = 176.dp

/** 网格列数。 */
private const val GRID_COLUMNS = 2

/** 列与列之间的水平间距（行间距由 LazyColumn 的 verticalArrangement 给）。 */
private val GridGap = 10.dp

/**
 * 返回键玻璃的显形阈值：内容从顶部滚过 10dp 才淡入。
 *
 * 和 `rememberTopBarGlassProgress` 里那个 `TOP_BAR_GLASS_TRIGGER` 是同一个数
 * —— 换成别的值，这一页的玻璃会比别的页面早亮 / 晚亮一截。
 */
private val BackGlassTrigger = 10.dp

/**
 * 金品掉落记录（地图分布顶栏右上角那颗 history 进来）。
 *
 * 数据是 `season.report.goldenItems`，**不是** `center.user.map.drop`
 * —— 前者是真正的掉落记录（按时间倒序的明细），后者抓包里恒返回空数组
 * （见 `IdeMethod.GoldenItems`）。
 *
 * 每张卡片：图标在上、文字三行在下（名称 / 产出地图·难度 / 掉落时间）。
 * 两列排布下横向塞「左图标 + 右三行」会把「精绝古城 · 折磨I」压成省略号，
 * 所以改竖排 —— 图标放大是这一页的主角。
 *
 * 缓存由 [MapDistributionViewModel] 一起管（`StoreKey.DROP_LOG_CACHE`）：
 * 进来先摆上次那份，网络回来再替换；失败不覆盖，断网时至少还能看。
 */
@Composable
fun DropLogScreen(
    viewModel: MapDistributionViewModel,
    onBack: () -> Unit,
    liquidGlassEnabled: Boolean = true,
) {
    val records by viewModel.goldenItems.collectAsState()
    val total by viewModel.goldenTotal.collectAsState()
    val loaded by viewModel.goldenLoaded.collectAsState()
    val error by viewModel.goldenError.collectAsState()

    val scrollBehavior = MiuixScrollBehavior()
    val listState = rememberLazyListState()
    val topBarOverlap by rememberTopBarOverlap(listState, scrollBehavior)
    // ⚠️ 这一页的玻璃**直接读列表自己的滚动位置**，不走
    // `rememberTopBarGlassProgress(scrollBehavior)`：那条路读的是
    // `TopAppBarState.contentOffset`，在 `SmallTopAppBar` 上它不随这一页的
    // LazyColumn 变化（同样的顶栏写法在别的二级页能亮，这一页不亮，实测如此）。
    // 判据不变：滚过阈值显形，滑回顶部收掉。
    val backGlassProgress = rememberBackGlassProgress(listState)

    // 每次进来都拉一次：缓存只负责首帧，不负责新鲜度。失败了 loadGoldenItems
    // 内部不会清空已有列表，所以从缓存进来的那几件还在
    LaunchedEffect(Unit) {
        viewModel.loadGoldenItems(force = true)
    }

    // 分好行再交给 LazyColumn：每帧重组都重新 chunk 一次纯属浪费
    val rows = remember(records) { records.chunked(GRID_COLUMNS) }

    BarBlurHost(enabled = liquidGlassEnabled) {
        val pageBackdrop = LocalPageBackdrop.current
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            topBar = {
                GlassTopAppBar(
                    title = "掉落记录",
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
                        // 甩到列表顶 / 底时的一记轻振动（NexioSchedule 同款）
                        .scrollEndHaptic()
                        // GlassTopAppBar 的浮动/渐进模糊读 scrollBehavior 的滚动偏移
                        .nestedScroll(scrollBehavior.nestedScrollConnection),
                    contentPadding = PaddingValues(
                        start = 12.dp,
                        top = 12.dp + innerPadding.calculateTopPadding(),
                        end = 12.dp,
                        bottom = 12.dp + innerPadding.calculateBottomPadding(),
                    ),
                    verticalArrangement = Arrangement.spacedBy(GridGap),
                ) {
                    // 三种"空"要分开说：没拉到（未登录 / 网络）、正在拉、以及这个号
                    // 确实还没出过金。只有一个空列表是分不出这三种情况的
                    if (records.isEmpty()) {
                        item(key = "hint") {
                            HintBlock(
                                text = when {
                                    !loaded && !error.isNullOrBlank() -> "掉落记录没拉到：$error"
                                    !loaded -> "正在获取掉落记录…"
                                    else -> "这个赛季还没有金品掉落记录"
                                },
                            )
                        }
                    } else {
                        item(key = "summary") {
                            Text(
                                text = summaryText(total = total, shown = records.size),
                                modifier = Modifier.padding(horizontal = 4.dp),
                                fontSize = 12.sp,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            )
                        }
                        items(rows) { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(GridGap),
                            ) {
                                row.forEach { item ->
                                    DropLogCard(
                                        item = item,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                // 末行只有一条时补一个空位，否则它会被拉成整行宽
                                repeat(GRID_COLUMNS - row.size) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                        // 列表已经有内容但这一轮拉失败了：把原因补在末尾，
                        // 别让用户以为看到的就是最新的
                        if (!error.isNullOrBlank()) {
                            item(key = "stale") {
                                HintBlock(text = "刷新失败，下面是上一次的记录：$error")
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * 返回键玻璃的显隐进度：滚过 [BackGlassTrigger] 淡入，滑回顶部淡出。
 *
 * 显隐曲线复用顶栏那套 [glassProgressSpec]（出现 response 0.6 / 消失 0.4、
 * 临界阻尼），所以节奏和别的页面是同一个。
 *
 * ⚠️ 用 `snapshotFlow` 订阅而不是 `derivedStateOf` 读进组合：后者会让整页
 * 在滚动时每帧重组一次，这里只需要推动那一颗玻璃。
 */
@Composable
private fun rememberBackGlassProgress(listState: LazyListState): State<Float> {
    val triggerPx = with(LocalDensity.current) { BackGlassTrigger.roundToPx() }
    // 内容不够长时列表滚不动，靠这一条兜底：手指在顶部往下拉也能把玻璃带出来，
    // 和长页面的手感一致（全项目都是这条判据，见 glassShouldShow）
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

/**
 * 顶部那句说明。
 *
 * `total` 比 `shown` 大时才提"只显示了最近 N 件"：服务端现在是全量下发
 * （抓包里两者相等），这里只是给以后改成截断留个出口。
 */
private fun summaryText(total: Int, shown: Int): String = when {
    total > shown -> "共 $total 件，这里显示最近 $shown 件"
    total > 0 -> "共 $total 件金品掉落"
    else -> "共 $shown 件金品掉落"
}

/**
 * 一件掉落记录：上面是掉落物图标，下面三行（名称 / 地图·难度 / 时间）。
 *
 * 图标**不带品质边框**：官方那两张框在这种小格子里会吃掉一圈有效面积，
 * 而这一页要的就是"图标看得清"。
 *
 * @param item 服务端下发的原始记录。时间直接用 `dropTime` —— 它是服务端按东八区
 *   格式化好的 `yyyy-MM-dd HH:mm:ss`，本地再格式化一遍只会引入时区问题。
 */
@Composable
private fun DropLogCard(
    item: GoldenDropDto,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.height(DropCardHeight),
        colors = CardDefaults.defaultColors(color = MiuixTheme.colorScheme.surfaceContainer),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // 图标吃掉文字之外的全部高度：两列卡片里它就该是最大的一块
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                if (item.iconURL.isNotBlank()) {
                    AsyncImage(
                        model = item.iconURL,
                        contentDescription = item.itemName,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(2.dp),
                        contentScale = ContentScale.Fit,
                    )
                } else {
                    // 新物品的 CDN 图偶尔会比接口晚几天，别画一张裂图
                    Text(
                        text = "?",
                        fontSize = 22.sp,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    )
                }
            }
            Text(
                text = item.itemName.ifBlank { "未知物品" },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                // 没有难度名（老记录）或没有地图名（新图没进配置）时，
                // stageLabel 只画有的那一段，不会留下一个孤零零的「· 折磨I」
                text = item.stageLabel.ifBlank { "未知地图" },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                fontSize = 11.sp,
                color = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.72f),
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = item.dropTime,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                fontSize = 10.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
        }
    }
}

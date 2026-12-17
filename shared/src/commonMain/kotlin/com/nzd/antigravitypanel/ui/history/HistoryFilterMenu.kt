package com.nzd.antigravitypanel.ui.history

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import com.nzd.antigravitypanel.data.db.MatchEntity
import com.nzd.antigravitypanel.data.remote.dto.GameConfigDto
import com.nzd.antigravitypanel.domain.DateRange
import com.nzd.antigravitypanel.domain.GameMode
import com.nzd.antigravitypanel.domain.MatchFilter
import com.nzd.antigravitypanel.domain.Outcome
import com.nzd.antigravitypanel.domain.availableMaps
import com.nzd.antigravitypanel.domain.difficultyOptionsForMode
import com.nzd.antigravitypanel.ui.component.GlassMenuLayer
import com.nzd.antigravitypanel.ui.component.LocalPageBackdrop
import com.nzd.antigravitypanel.ui.component.imageVector
import com.nzd.antigravitypanel.ui.component.rememberGlassMenuState
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassIconDropdownMenu
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Tune
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 模式下拉：机甲排位不计入统计口径，所以不列出来。 */
private val MODE_OPTIONS = listOf(GameMode.HUNT, GameMode.TOWER, GameMode.TIME_HUNT)

/**
 * 战绩筛选：顶栏右上角图标 + 级联下拉，五个维度（模式 / 地图 / 难度 / 日期 / 场次）
 * 各占一个子菜单。0.9.5 换成 `GlassIconDropdownMenu`（子菜单自带返回头与分割线），
 * 触发按钮 `GlassIconButton` 挂 `glassPopupAnchor`，弹层经 [GlassMenuLayer] 进根宿主。
 *
 * 地图和难度的选项来自**数据本身和配置下发**，不是写死的：官方随时会加地图、调难度表。
 *
 * 两个实现上的注意点：
 * - 子菜单的展开状态是按**位置**（第几个 entry 的第几个 item）记的，不是按对象身份，
 *   所以每次重组重建 `DropdownItem` 没问题——但**顺序必须稳定**，别让表长在菜单开着的时候变。
 * - [collapseOnSelection] 给 false：五个维度常常要连着调，选完一个就收起来的话得反复点开。
 *   关掉靠点周围空白。
 */
@Composable
fun HistoryFilterMenu(
    filter: MatchFilter,
    allMatches: List<MatchEntity>,
    config: GameConfigDto,
    onFilterChange: (MatchFilter) -> Unit,
    enabled: Boolean = true,
) {
    val mapOptions = remember(allMatches, config, filter.mode) {
        listOf(null to "全部地图") +
            availableMaps(allMatches, config, filter.mode).map { (id, name) -> id to name }
    }
    // 难度档位**按模式给**：塔防没有超限但有练习 / 新手关 / 训练场，追猎反过来。
    // 先选了模式再开难度菜单时，列表必须跟着变，否则会出现一个该模式下不存在的选项。
    val difficulties = remember(config, filter.mode) {
        difficultyOptionsForMode(filter.mode, config)
    }

    val entry = DropdownEntry(
        items = listOf(
            DropdownItem(
                text = "模式",
                summary = filter.mode?.label ?: "全部模式",
                children = buildList {
                    add(
                        DropdownItem(
                            text = "全部模式",
                            selected = filter.mode == null,
                            onClick = { onFilterChange(filter.copy(mode = null, mapId = null)) },
                        ),
                    )
                    MODE_OPTIONS.forEach { mode ->
                        add(
                            DropdownItem(
                                text = mode.label,
                                selected = filter.mode == mode,
                                // 换了模式之后旧的地图选择已经没意义，跟着重置
                                onClick = { onFilterChange(filter.copy(mode = mode, mapId = null)) },
                            ),
                        )
                    }
                },
            ),
            DropdownItem(
                text = "地图",
                summary = mapOptions.firstOrNull { it.first == filter.mapId }?.second ?: "全部地图",
                children = mapOptions.map { (id, name) ->
                    DropdownItem(
                        text = name,
                        selected = filter.mapId == id,
                        onClick = { onFilterChange(filter.copy(mapId = id)) },
                    )
                },
            ),
            DropdownItem(
                text = "难度",
                summary = filter.difficulty ?: "全部难度",
                children = buildList {
                    add(
                        DropdownItem(
                            text = "全部难度",
                            selected = filter.difficulty == null,
                            onClick = { onFilterChange(filter.copy(difficulty = null)) },
                        ),
                    )
                    difficulties.forEach { name ->
                        add(
                            DropdownItem(
                                text = name,
                                selected = filter.difficulty == name,
                                onClick = { onFilterChange(filter.copy(difficulty = name)) },
                            ),
                        )
                    }
                },
            ),
            DropdownItem(
                text = "日期",
                summary = filter.range.label,
                children = DateRange.entries.map { range ->
                    DropdownItem(
                        text = range.label,
                        selected = filter.range == range,
                        onClick = { onFilterChange(filter.copy(range = range)) },
                    )
                },
            ),
            DropdownItem(
                text = "场次",
                summary = filter.outcome.label,
                children = Outcome.entries.map { outcome ->
                    DropdownItem(
                        text = outcome.label,
                        selected = filter.outcome == outcome,
                        onClick = { onFilterChange(filter.copy(outcome = outcome)) },
                    )
                },
            ),
        ),
    )

    val anchor = rememberGlassPopupAnchor()
    val menu = rememberGlassMenuState()
    val dismiss = remember(menu) { menu::dismiss }
    val backdrop = LocalPageBackdrop.current
    val tint = MiuixTheme.colorScheme.onSurface

    GlassMenuLayer(menu) {
        GlassIconDropdownMenu(
            show = menu.isOpen,
            onDismissRequest = dismiss,
            anchor = anchor,
            anchorContent = { Icon(MiuixIcons.Symbol.Tune.imageVector, null, tint = tint) },
            entries = listOf(entry),
            backdrop = backdrop,
            collapseOnSelection = false,
        )
    }
    GlassIconButton(
        onClick = { if (menu.isOpen) menu.dismiss() else menu.open() },
        modifier = Modifier
            .alpha(if (enabled) 1f else 0.38f)
            .glassPopupAnchor(
                anchor = anchor,
                cornerRadius = GlassTopAppBarDefaults.ButtonSize / 2,
                floating = true,
            ),
    ) {
        Icon(
            imageVector = MiuixIcons.Symbol.Tune.imageVector,
            contentDescription = "筛选",
            modifier = Modifier.glassPopupAnchorContent(anchor),
            tint = tint,
        )
    }
}

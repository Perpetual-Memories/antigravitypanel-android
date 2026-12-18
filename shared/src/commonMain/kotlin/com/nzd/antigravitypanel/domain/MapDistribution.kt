package com.nzd.antigravitypanel.domain

import com.nzd.antigravitypanel.data.db.MatchEntity
import com.nzd.antigravitypanel.data.remote.dto.GameConfigDto
import com.nzd.antigravitypanel.data.remote.dto.MapStatsDto

/**
 * 单张地图的统计。地图分布页的一张卡片就是一个实例。
 *
 * 两种口径，看 [official]：
 * - **官方**（true）：来自 `center.user.map.stats`，数是**通关**，服务端口径，
 *   和官方小程序 / PC 端显示得一模一样。
 * - **本地**（false）：来自本地库，数是**场次**（含没打完、输了的）。
 *   没登录 / 只有 JSON 导入时只能用它。
 */
data class MapStatEntry(
    val mapId: Int,
    val name: String,
    val total: Int,
    /** 通关数。**只有本地口径有值**，官方口径下是 0（服务端不细分这个）。 */
    val win: Int,
    /** 难度 -> 场次，按场次降序。key 可能为 null（难度表里查不到）。 */
    val byDifficulty: List<DifficultyCount>,
    /** true 表示 [total] 与 [byDifficulty] 走的是官方 `center.user.map.stats`。 */
    val official: Boolean = false,
    /**
     * 只有官方口径才填：本地算出来的通关率（0~100）。
     *
     * 官方口径下 [total] 是"通关数"，拿它当分母算通关率必然是 100%，
     * 所以那条进度得用本地的 win/plays 另算一个。
     */
    val localWinRate: Int = 0,
) {
    /** 通关率，0~100。没有打完的局时返回 0，别显示 NaN。 */
    val winRate: Int get() = when {
        total == 0 -> 0
        official -> localWinRate
        else -> win * 100 / total
    }
}

data class DifficultyCount(
    val name: String,
    val total: Int,
    val win: Int,
)

/**
 * 僵尸猎场积分权重。
 *
 * 只认这四档：英雄 1 / 炼狱 2 / 超限 3 / 折磨 4。
 * 普通、困难、挑战（塔防的默认关归一过来的）都不计分 —— 用户给的口径里没有它们。
 */
private val HUNT_SCORE_WEIGHTS: Map<String, Int> = mapOf(
    "英雄" to 1,
    "炼狱" to 2,
    "超限" to 3,
    "折磨" to 4,
)

/**
 * 一张图的「僵尸猎场积分」= Σ 各难度通关数 × 权重。
 *
 * ⚠️ 分子跟着卡片的数字走，分母不能用错：
 * - **官方口径**（[MapStatEntry.official]）下 [DifficultyCount.total] 就是该难度的
 *   **通关数**（`center.user.map.stats` 的 `mapModeData`），直接乘；
 * - **本地兜底**时 [DifficultyCount.total] 是**场次**（含没打完 / 输了的），
 *   通关数在 [DifficultyCount.win]，所以改用 win —— 否则打一半退出的局也会攒积分。
 *
 * 难度名是 [difficultyBucketOf] 归一后的档位名（折磨I~VI 已经折成「折磨」），
 * 不用再处理原始名。
 */
fun MapStatEntry.huntScore(): Int = byDifficulty.sumOf { count ->
    val weight = HUNT_SCORE_WEIGHTS[count.name] ?: return@sumOf 0
    weight * if (official) count.total else count.win
}

/**
 * 按地图聚合。
 *
 * 数据源是**本地库**而不是 `center.user.map.stats`：后者要按模式传中文参数、
 * 且只覆盖服务端滚动窗口内的对局，而本地库是唯一完整的历史来源（P2 的全部意义就在这）。
 *
 * 机甲排位（[GameMode.MECHA]）默认排除，与 NZM 的统计口径一致。
 */
fun aggregateByMap(
    matches: List<MatchEntity>,
    config: GameConfigDto = GameConfigDto(),
    mode: GameMode? = GameMode.HUNT,
    includeMecha: Boolean = false,
): List<MapStatEntry> {
    val grouped = LinkedHashMap<Int, MutableList<MatchEntity>>()
    for (m in matches) {
        val resolved = modeOf(m.mapId)
        if (!includeMecha && resolved == GameMode.MECHA) continue
        if (mode != null && resolved != mode) continue
        grouped.getOrPut(m.mapId) { ArrayList() }.add(m)
    }

    return grouped.entries
        .map { (mapId, list) ->
            val mapMode = modeOf(mapId)
            // 分组键用**档位名**（difficultyBucketOf）而不是原始难度名：
            // 官方把 折磨I~VI 合成一列「折磨」、把塔防的「默认」认成「挑战」。
            // 用原始名分组的话，塔防和时空追猎会横着排出六列折磨，而且塔防多一列「默认」。
            // 解析不出来时**带上编号**（官方是 `难度${iSubModeType}`），不要糊成一个「未知」桶：
            // 几个不同编号会并成一列，既看不出有几个难度，也丢了"到底哪个号没覆盖到"这条线索。
            val byDifficulty = list
                .groupBy { difficultyBucketOf(it.subModeType, mapMode, config) ?: "难度${it.subModeType}" }
                .map { (name, sub) ->
                    DifficultyCount(
                        name = name,
                        total = sub.size,
                        win = sub.count { it.finished && it.isWin },
                    )
                }
                .sortedWith(compareByDescending<DifficultyCount> { it.total }.thenBy { it.name })
            MapStatEntry(
                mapId = mapId,
                name = mapNameOf(mapId, config),
                total = list.size,
                win = list.count { it.finished && it.isWin },
                byDifficulty = byDifficulty,
            )
        }
        .sortedWith(compareByDescending<MapStatEntry> { it.total }.thenBy { it.mapId })
}

/**
 * **官方口径**：把 `center.user.map.stats` 的结果按地图、按难度摊开。
 *
 * 这就是官方小程序 / PC 端显示的那套数，算法照官方前端的 `GC()` 逐行搬：
 *
 * ```js
 * let s = Object.values(mapInfo).filter(e => e.mode === mode);
 * for (let e of s) {
 *     let n = e.name;
 *     if (n.includes('新手关') || n.includes('竞速') || n === '月海火线') continue;
 *     let a = stats.find(x => String(x.map_id) === String(e.id));
 *     let o = a ? a.total : 0;
 *     let d = {};
 *     if (e.dungeonList) for (let t of e.dungeonList) {
 *         let cnt = a?.mapModeData?.[t.id] || 0;
 *         let name = difficultyInfo[t.difficulty]?.name || '未知';
 *         name.includes('折磨') && (name = '折磨');
 *         (name === '挑战模式' || name === '默认' || name === '挑战') && (name = '挑战');
 *         d[name] = (d[name] || 0) + cnt;
 *     }
 *     let p = Object.entries(d).map(([l,c]) => ({label:l, count:c}))
 *              .sort((x,y) => (Hs[x.label]||99) - (Hs[y.label]||99));
 * }
 * ```
 *
 * 三个容易做错的点：
 *
 * 1. **`mapModeData` 的 key 是副本 id，不是 `iSubModeType`**。必须拿地图自己的
 *    `dungeonList` 翻译（`dungeon.difficulty` 才是 `iSubModeType`）。直接拿
 *    `iSubModeType` 去查 `mapModeData` 一条都查不到。
 * 2. **这张图支持的难度即使 0 场也要摆出来**（官方就是 `d[name] = (d[name]||0) + cnt`）。
 *    一张图到底支持哪些难度本身就是信息，按实际场次过滤的话每张卡的列数都不一样。
 * 3. **跳过新手关 / 竞速 / 月海火线**，官方是这么过滤的（等价于 `supportStatistics=false`）。
 *
 * @param localWins 本地算出来的 `mapId -> 通关率`，只用来给卡片底部那条进度提供分母。
 */
fun buildOfficialMapStats(
    stats: List<MapStatsDto>,
    config: GameConfigDto = GameConfigDto(),
    mode: GameMode = GameMode.HUNT,
    localWins: Map<Int, Int> = emptyMap(),
): List<MapStatEntry> {
    val serverMode = mode.serverMode
    val byMapId = stats.associateBy { it.map_id }

    return config.mapInfo.values
        .asSequence()
        .filter { it.mode == serverMode }
        // 官方按名字排除这三类（等价于 supportStatistics = false）
        .filterNot {
            it.name.contains("新手关") || it.name.contains("竞速") || it.name == "月海火线"
        }
        .map { info ->
            val hit = byMapId[info.id]
            val counts = LinkedHashMap<String, Int>()
            for (dungeon in info.dungeonList.orEmpty()) {
                val name = difficultyBucketOf(dungeon.difficulty, mode, config) ?: continue
                val count = hit?.mapModeData?.get(dungeon.id.toString()) ?: 0
                counts[name] = (counts[name] ?: 0) + count
            }
            MapStatEntry(
                mapId = info.id,
                // 名字用 mapNameOf 兜一层：配置了不法时是官方名，
                // 配置里这张图压根没下发时（概率极低但发生过）退到内置表
                name = mapNameOf(info.id, config),
                total = hit?.total ?: 0,
                win = 0,
                byDifficulty = counts
                    .map { (name, count) -> DifficultyCount(name, count, 0) }
                    .sortedWith(compareBy<DifficultyCount> { difficultyRank(it.name) }.thenBy { it.name }),
                official = true,
                localWinRate = localWins[info.id] ?: 0,
            )
        }
        .toList()
}
/**
 * 合并官方口径和本地口径：**官方优先，逐图退到本地**。
 *
 * 必要条件：[official] 是 [buildOfficialMapStats] 的产物，它会替配置里的每一张图都生成
 * 条目（没统计的下发的图填 0）。所以**不能**只看"official 这条列表空不空"来二选一 ——
 * 官方一到位就把本地全丢掉，这正是 S4 那两张新图显示成 0 的原因：
 * `center.user.map.stats` 当时还没把它们纳进去，但同样的对局本地库里查得到
 * （历史战绩页能看到具体对局就是证据）。
 *
 * 规则：
 * - [officialIds] 里的图：服务端真的给了数，用官方的（口径是「通关」）。
 * - 其余图：官方那个 0 是"没下发行"，不是"打了 0 场"，本地有就用本地的
 *   （[MapStatEntry.official] 变 false，卡片标签跟着变成「总场次」）。
 * - 本地有、但配置里压根没有的图追加到末尾 —— 配置比客户端旧的时候会有这种图。
 *
 * @param officialIds `center.user.map.stats` 响应里出现过的 `map_id`。
 */
fun mergeMapStats(
    official: List<MapStatEntry>,
    local: List<MapStatEntry>,
    officialIds: Set<Int>,
): List<MapStatEntry> {
    val localById = local.associateBy { it.mapId }
    val merged = official.map { entry ->
        if (entry.mapId in officialIds) entry else localById[entry.mapId] ?: entry
    }
    val knownIds = official.mapTo(mutableSetOf()) { it.mapId }
    val extras = local.filter { it.mapId !in knownIds }
    return if (extras.isEmpty()) merged else merged + extras
}

/**
 * 一个赛季：标题 + 这个赛季上线的地图。
 *
 * [key] 是给**筛选 / 持久化**用的短键（`S0`），[title] 是页面上那行小标题（`S0 赛季`）。
 * 分开存是因为 title 带着「赛季」两个字，哪天文案改了，用它当持久化 key 的话
 * 用户存下来的勾选会全部失效、默默退回全选。
 */
data class MapSeason(
    val key: String,
    val title: String,
    val mapIds: List<Int>,
)

/**
 * 猎场的赛季归属，新的在前 —— 官方前端的展示顺序就是从 S4 一路排到 S0。
 *
 * 次序直接抄前端的 `Hs.僵尸猎场`（地图分布页就是按它在 `Hs` 里的下标排序的）：
 *
 * ```js
 * 僵尸猎场: [朔望计划, 禁魔岛, 销金之城, 丛林魅影, 樱之渊, 樱之城,
 *            昆仑神宫, 精绝古城, 黑暗复活节, 大都会, 冰点源起]
 * ```
 *
 * 注意 S2 是**樱之渊在前**（19 然后 13）—— 和「樱之城」听起来像主打图无关，官方就这么排。
 *
 * 按 **mapId** 分组而不是按地图名：名字会随 `center.config.list` 下发的内容变
 * （时空追猎那几张在配置里叫「根除异变」，我们的兜底表里叫「根除变异」），
 * 拿名字当 key 迟早在某个模式上对不上。id 是稳定的。
 */
private val HUNT_SEASON_ORDER: List<MapSeason> = listOf(
    // S4·朔望计划（2026-09-22）：朔望计划 + 禁魔岛；季中新增联动图 24 大都会×灵笼
    MapSeason("S4", "S4 赛季", listOf(20, 22, 24)),
    MapSeason("S3", "S3 赛季", listOf(18, 15)),
    MapSeason("S2", "S2 赛季", listOf(19, 13)),
    MapSeason("S1", "S1 赛季", listOf(16, 17)),
    MapSeason("S0", "S0 赛季", listOf(12, 14, 21)),
)

/**
 * 塔防的赛季归属（用户给的对应关系），同样是新的在前。
 *
 * ```
 * S4 银河战舰 / S3 失落游轮 / S2 蔷薇庄园 / S1 联盟大厦 / S0 空间站 + 20号星港
 * ```
 *
 * ⚠️ 塔防-新手关（308）**不在任何一季里**，也不该出现在「其他地图」：
 * 它不是正经地图，摆上去就是一张永远 0 场的卡（见 [TOWER_HIDDEN_IDS]）。
 */
private val TOWER_SEASON_ORDER: List<MapSeason> = listOf(
    MapSeason("S4", "S4 赛季", listOf(311)),
    MapSeason("S3", "S3 赛季", listOf(310)),
    MapSeason("S2", "S2 赛季", listOf(309)),
    MapSeason("S1", "S1 赛季", listOf(306)),
    MapSeason("S0", "S0 赛季", listOf(300, 304)),
)

/** 哪些模式有赛季表（也就只有它们能做赛季筛选）。时空追猎没有，官方没下发。 */
private val SEASON_MODES: Map<GameMode, List<MapSeason>> = mapOf(
    GameMode.HUNT to HUNT_SEASON_ORDER,
    GameMode.TOWER to TOWER_SEASON_ORDER,
)

fun seasonOrderOf(mode: GameMode): List<MapSeason> = SEASON_MODES[mode].orEmpty()

/** 有赛季表的模式 —— 只有这两个能按赛季筛。 */
fun hasSeasonFilter(mode: GameMode): Boolean = mode in SEASON_MODES

/**
 * 展示用的地图 id（含**本地没打过**的），次序照官方前端。
 *
 * ⚠️ **只有时空追猎在这里**：猎场和塔防的次序都在各自的赛季表里
 * （[HUNT_SEASON_ORDER] / [TOWER_SEASON_ORDER]），那两张表本身就排完了，
 * 再留一份只会两边不同步（塔防加赛季时就是这么撞过一次）。
 *
 * 不含：
 * - 新手关（30 / 308 / 324）—— 不是正经地图
 * - 猎场竞速的旧 id（112 / 114 / 115）—— 名字和 12 / 14 / 21 完全一样，
 *   一起列会在「黑暗复活节」下面出现两张一模一样的卡
 *
 * 这两类只要本地真有对局，仍会被补到最后一节里（见 [groupMapsBySeason]），不丢数据。
 *
 * 月海火线（424）不在里面的原因见 [buildOfficialMapStats]：官方明确跳过它，
 * 摆上去就是一张永远 0 场的卡。
 */
private val DISPLAY_MAP_IDS: Map<GameMode, List<Int>> = mapOf(
    GameMode.TIME_HUNT to listOf(323, 322, 321),
)

/**
 * 连「其他地图」都不该出现的 id：**塔防-新手关**（308）。
 *
 * 用户明确要求塔防里不要它。之所以要单独列一个黑名单而不是"不在展示表里就完了"：
 * 本地真打过它时它会作为**表外地图**被补到最后一节，光改展示表挡不住。
 */
private val TOWER_HIDDEN_IDS: Set<Int> = setOf(308)

/**
 * 这张图在这个模式下是不是整个都不该出现（连兜底的「其他地图」也不摆）。
 *
 * 只对塔防生效：猎场-新手关（30）虽然也在展示表之外，但用户没要求删，
 * 而且它在本地真的打过时出现在「其他地图」里反而是一条线索（"打过这张"）。
 */
private fun isHidden(mode: GameMode, mapId: Int, name: String): Boolean {
    if (mode != GameMode.TOWER) return false
    // 名字再兜一道：服务端哪天下发一张叫「xx新手关」的塔防图，也该被挡住
    return mapId in TOWER_HIDDEN_IDS || name.contains("新手关")
}

/** 表外地名（打过但不在 [DISPLAY_MAP_IDS] 里）归到这一节。 */
private const val LEFTOVER_SECTION = "其他地图"

/** 地图分布页的一节：一个赛季（或一个模式的全部地图）+ 它下面的卡片。 */
data class MapSection(
    /**
     * 节标题。**空串表示不摆标题** —— 塔防和时空追猎没有赛季数据，
     * 硬安一个「塔防地图」当标题，在已经叫「塔防」的那个 Tab 底下只会显得啰嗦。
     */
    val title: String,
    val entries: List<MapStatEntry>,
)

/**
 * 按赛季（猎场、塔防）/ 模式（时空追猎）分节，并把没打过的地图补成 0 场。
 *
 * **补零是有意的**：分节之后"这个赛季有哪几张图"本身就是信息。只列打过的那几张，
 * S0 会只剩一张卡，看不出这个赛季一共几张图。官方 PC 端也是这么做的 ——
 * 它遍历 `config.mapInfo` 里该模式的全部地图，没有统计的填 0。
 *
 * 节内次序用官方次序而**不是**场次：卡片按赛季固定之后，位置就该是稳定的，
 * 否则"销金之城在哪一节第几张"每次同步完都变。
 *
 * @param seasons 勾了哪些赛季的 **key**（`S0`…）。**null = 没筛过**，全部显示；
 *   空集合是"一个都没勾"，那真的一个赛季都不显示。
 *   ⚠️ 被筛掉的赛季里的图**不能**漏进「其他地图」—— 那样筛选等于没生效：
 *   表外地图是按"赛季表覆盖到的全部 id"判定的，不是按当前可见的那些。
 */
fun groupMapsBySeason(
    mode: GameMode,
    stats: List<MapStatEntry>,
    config: GameConfigDto = GameConfigDto(),
    seasons: Set<String>? = null,
): List<MapSection> {
    val byId = stats.associateBy { it.mapId }
    val order = seasonOrderOf(mode)

    val result: List<MapSection>
    val covered: Set<Int>
    if (order.isNotEmpty()) {
        covered = order.flatMapTo(mutableSetOf()) { it.mapIds }
        result = order
            .filter { seasons == null || it.key in seasons }
            .map { season ->
                MapSection(season.title, season.mapIds.map { entryOf(it, byId, config) })
            }
    } else {
        // 没有赛季数据：整个模式一节，且不摆标题（见 [MapSection.title]）
        val ids = DISPLAY_MAP_IDS[mode].orEmpty()
        covered = ids.toSet()
        result = if (ids.isEmpty()) {
            emptyList()
        } else {
            listOf(MapSection("", ids.map { entryOf(it, byId, config) }))
        }
    }

    val leftovers = stats
        .asSequence()
        .map { it.mapId }
        // 表里一张图都没有时（配置还没拉到、表也没覆盖），别留一个空标题在那儿
        .filter { it !in covered && !isHidden(mode, it, byId[it]?.name ?: mapNameOf(it, config)) }
        .toList()

    return if (leftovers.isEmpty()) {
        result
    } else {
        result + MapSection(LEFTOVER_SECTION, leftovers.map { entryOf(it, byId, config) })
    }
}

/** 没打过这张图时补一个全 0 的条目，卡片照画，只是数字都是 0。 */
private fun entryOf(
    mapId: Int,
    byId: Map<Int, MapStatEntry>,
    config: GameConfigDto,
): MapStatEntry = byId[mapId] ?: MapStatEntry(
    mapId = mapId,
    name = mapNameOf(mapId, config),
    total = 0,
    win = 0,
    byDifficulty = emptyList(),
)

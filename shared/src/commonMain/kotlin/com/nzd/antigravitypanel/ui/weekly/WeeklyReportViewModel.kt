package com.nzd.antigravitypanel.ui.weekly

import com.nzd.antigravitypanel.data.remote.NzApi
import com.nzd.antigravitypanel.data.remote.dto.WeeklyHuntDto
import com.nzd.antigravitypanel.data.remote.dto.WeeklyItemInfoDto
import com.nzd.antigravitypanel.data.remote.dto.WeeklyKeywordDto
import com.nzd.antigravitypanel.data.remote.dto.WeeklyOverviewDto
import com.nzd.antigravitypanel.data.remote.dto.WeeklyPartnerDto
import com.nzd.antigravitypanel.data.remote.dto.WeeklyTowerDto
import com.nzd.antigravitypanel.data.repo.WeeklyReportCache
import com.nzd.antigravitypanel.data.repo.WeeklyReportCacheCodec
import com.nzd.antigravitypanel.data.store.KeyValueStore
import com.nzd.antigravitypanel.data.store.StoreKey
import com.nzd.antigravitypanel.domain.WeeklyPeriod
import com.nzd.antigravitypanel.domain.lastWeekPeriod
import com.nzd.antigravitypanel.util.currentEpochSeconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 周报（概览 / 收获 / 猎场 / 塔防 / 关键词 / 搭档）。
 *
 * 六个 method **并行发**：官方 H5 也是 `Promise.allSettled` 一次打出去的，
 * 串行发等于把六个 RTT 叠起来，冷启动那一屏会明显慢一拍。
 *
 * 各块**互不连坐**：每块各自 `runCatching`，一块失败不影响另外几块渲染。
 * 只有全部挂掉才把错误抛给页面 —— 那时候屏上确实没有任何可看的东西。
 *
 * @param cachedSeed 冷启动时**同步**读到的那份 `WeeklyReportCache` 原文
 *   （宿主预热存储后 peek 的）。走 suspend 的话第一帧早画完了，页面会先空一屏。
 *   **只在缓存那一周等于"现在的上周"时才回填**，跨周的旧数字比空着更误导。
 */
class WeeklyReportViewModel(
    private val api: NzApi,
    private val store: KeyValueStore? = null,
    cachedSeed: String? = null,
) {

    /**
     * @param period 当前展示的周。**在 [load] 里按当下时间重算**，
     *   不在构造时定死：app 可能跨周一直开着（后台驻留），
     *   构造时的"上周"到点就成了"上上周"。
     * @param error 仅在全部失败时有值；单块失败由对应字段为 null 体现。
     */
    data class State(
        val period: WeeklyPeriod = lastWeekPeriod(currentEpochSeconds()),
        val loading: Boolean = false,
        val loaded: Boolean = false,
        val error: String? = null,
        val overview: WeeklyOverviewDto? = null,
        val hunt: WeeklyHuntDto? = null,
        val tower: WeeklyTowerDto? = null,
        val itemInfo: WeeklyItemInfoDto? = null,
        /** 关键词与彩蛋同一个 method，所以打包在一个对象里。 */
        val keyword: WeeklyKeywordDto? = null,
        /** 上周没组过队时服务端回 null，这里就保持 null。 */
        val partner: WeeklyPartnerDto? = null,
    ) {
        /** 上周一场没打（三个模式的场次都是 0，或者概览压根没拿到）。 */
        val noGames: Boolean
            get() {
                val counts = overview ?: return hunt == null && tower == null
                return counts.totalGames == 0
            }

        val hasHunt: Boolean get() = (hunt?.huntGameCount ?: 0) > 0

        val hasTower: Boolean get() = (tower?.towerGameCount ?: 0) > 0
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private var job: Job? = null

    init {
        // 冷启动回填：只有"缓存里那一周 == 现在的上周"才用，否则宁可空着等网络。
        // 顶栏写的是「第 N 周周报」，摆上一周的旧数字会被当成这一周的成绩。
        val cached = cachedSeed?.let(WeeklyReportCacheCodec::decode)
        if (cached != null && cached.dtstatdate == _state.value.period.dtstatdate) {
            _state.update {
                it.copy(
                    loaded = true,
                    overview = cached.overview,
                    itemInfo = cached.itemInfo,
                    hunt = cached.hunt,
                    tower = cached.tower,
                    keyword = cached.keyword,
                    partner = cached.partner,
                )
            }
        }
    }

    /**
     * 拉取。重复进页面会 [force] 重拉 —— 周报一周才变一次，但"什么时候变"
     * 是服务端说了算（周一凌晨跑批），本地没法预判，所以缓存只负责首帧、不负责新鲜度。
     */
    fun load(force: Boolean = false) {
        if (job?.isActive == true && !force) return
        if (!api.hasCookie()) {
            _state.update {
                it.copy(loading = false, loaded = true, error = "还没有导入凭证，先在账号里贴一份")
            }
            return
        }

        val period = lastWeekPeriod(currentEpochSeconds())
        job?.cancel()
        job = scope.launch {
            _state.update { it.copy(period = period, loading = true, error = null) }

            val overview = async { runCatching { api.weeklyOverview(period.dtstatdate) } }
            val itemInfo = async { runCatching { api.weeklyItemInfo(period.dtstatdate) } }
            val hunt = async { runCatching { api.weeklyHunt(period.dtstatdate) } }
            val tower = async { runCatching { api.weeklyTower(period.dtstatdate) } }
            val keyword = async { runCatching { api.weeklyKeyword(period.dtstatdate) } }
            val partner = async { runCatching { api.weeklyPartner(period.dtstatdate) } }

            val overviewResult = overview.await()
            val itemInfoResult = itemInfo.await()
            val huntResult = hunt.await()
            val towerResult = tower.await()
            val keywordResult = keyword.await()
            val partnerResult = partner.await()

            val allFailed = overviewResult.isFailure && itemInfoResult.isFailure &&
                huntResult.isFailure && towerResult.isFailure &&
                keywordResult.isFailure && partnerResult.isFailure
            _state.update {
                it.copy(
                    loading = false,
                    loaded = true,
                    error = if (allFailed) {
                        overviewResult.exceptionOrNull()?.message ?: "周报没拉到"
                    } else {
                        null
                    },
                    // 失败的那块保持 null，不拿上一次的数据顶替：周报是按周切的，
                    // 上一周的数字留着只会让人以为这周也这样
                    overview = overviewResult.getOrNull(),
                    itemInfo = itemInfoResult.getOrNull(),
                    hunt = huntResult.getOrNull(),
                    tower = towerResult.getOrNull(),
                    keyword = keywordResult.getOrNull(),
                    // 注意 partner 本身可空：`getOrNull()` 拿到 null 有两种情况
                    // —— 请求失败，以及服务端明确回 `data: null`（上周没组队）。
                    // 展示上两者一样（不摆这块），所以不用再区分。
                    partner = partnerResult.getOrNull(),
                )
            }

            // 落盘只在"真拿到东西"时做：全挂那一轮写进去的是一份空缓存，
            // 下次冷启动会先白高兴一场
            val snapshot = _state.value
            if (overviewResult.isSuccess || itemInfoResult.isSuccess ||
                huntResult.isSuccess || towerResult.isSuccess
            ) {
                persist(snapshot)
            }
        }
    }

    /**
     * 写缓存。失败就算了 —— 缓存是锦上添花，不能因为它让整页报错。
     *
     * `partner` 为 null 有两种含义（没组队 / 请求失败），存进去都不影响：
     * 回填时 null 就是"不摆这块"。
     */
    private suspend fun persist(state: State) {
        val target = store ?: return
        val cache = WeeklyReportCache(
            dtstatdate = state.period.dtstatdate,
            rangeLabel = state.period.rangeLabel,
            weekIndex = state.period.weekIndex,
            overview = state.overview,
            itemInfo = state.itemInfo,
            hunt = state.hunt,
            tower = state.tower,
            keyword = state.keyword,
            partner = state.partner,
            savedAtSec = currentEpochSeconds(),
        )
        runCatching {
            target.write(StoreKey.WEEKLY_REPORT_CACHE, WeeklyReportCacheCodec.encode(cache))
        }
    }

    fun close() {
        scope.cancel()
    }
}

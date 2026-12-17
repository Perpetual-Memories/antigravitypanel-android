package com.nzd.antigravitypanel.ui.signin

import com.nzd.antigravitypanel.data.credential.MiniProgramCredential
import com.nzd.antigravitypanel.data.remote.NzApi
import com.nzd.antigravitypanel.data.signin.SignInCacheCodec
import com.nzd.antigravitypanel.data.signin.SignInOutcome
import com.nzd.antigravitypanel.data.signin.SignInRepository
import com.nzd.antigravitypanel.data.signin.SignInStatus
import com.nzd.antigravitypanel.data.signin.toStatus
import com.nzd.antigravitypanel.data.store.KeyValueStore
import com.nzd.antigravitypanel.data.store.StoreKey
import com.nzd.antigravitypanel.ui.home.describeSyncError
import com.nzd.antigravitypanel.util.currentEpochSeconds
import com.nzd.antigravitypanel.util.serverDateKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class SignInUiState(
    val status: SignInStatus = SignInStatus(),
    /**
     * 手上有一份能看的数字（本次拉到的，或冷启动缓存）。
     *
     * 和 `status.date.isEmpty()` 不是一回事：没登录时 status 是全零，
     * 但"全零"和"没拿到"在 UI 上是两种完全不同的话，不能用前者去推后者。
     */
    val available: Boolean = false,
    val loading: Boolean = false,
    /** 正在打签到接口（而不是只拉看板）。按钮要转圈。 */
    val signing: Boolean = false,
    val error: String? = null,
)

/**
 * 签到页 / 概览签到卡的状态。
 *
 * **凭证就绪时自动补签**（`refresh` 里做完），每天只试一次——
 * 不开后台定时任务：Android 的后台管理越来越严，没有自启动权限时周期任务基本不生效，
 * 而"打开 app 顺手签一下"这件事本来就发生在用户会用这个 app 的时刻，漏签概率可接受。
 *
 * 任务中心的每日 / 每周奖励是**另一件事**：它和签没签到无关，没签到的日子也照样能领。
 * 所以两条路各自去重，互不阻塞——签到失败不影响领奖励，领奖励失败也不该把签到卡打没。
 *
 * **领取时机**（宿主那边按这个接线，别只留冷启动一条）：
 * - 冷启动 / 刚登录
 * - 顶栏那个刷新按钮
 * - 两个开关里任一个被打开
 *
 * 只留冷启动的话，「每日完成1局」会是"早上开了 app（那时还没打完那一局），
 * 白天打完了再点刷新也不去领"，非得杀掉 app 重开才拿得到。
 *
 * 重复跑不会有副作用：签到按「日期|openid」去重；任务那边只挑服务端标了
 * `isfinished && !isawarded` 的去领，**已经领完的压根不会进领取请求**。
 * 今天领完再开 app 时首页直接打勾，靠的是缓存里那份 [SignInStatus.dailyTask]。
 */
class SignInViewModel(
    api: NzApi,
    private val store: KeyValueStore,
    /**
     * 冷启动时**同步**读到的缓存原文（宿主在 `setContent` 之前预热好存储后取的）。
     * 走 suspend 的话第一帧早就画完了，签到卡会先闪一帧"需要登录"。
     */
    cachedSeed: String? = null,
) {
    private val repository = SignInRepository(api, store)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val celebrationBus = SignInCelebrationBus()

    /**
     * 这一轮**真的签上了**才发一条，概览页统一弹 Snackbar。
     *
     * 只是把状态读回来（今天早签过、缓存里已经是已签到）不发 —— 那就是噪音。
     */
    val celebrations: Flow<SignInCelebration> = celebrationBus.events

    private val seeded = cachedSeed?.let { SignInCacheCodec.decode(it) }
        ?.toStatus(serverDateKey(currentEpochSeconds()))

    private val _state = MutableStateFlow(
        seeded?.let { SignInUiState(status = it, available = true) } ?: SignInUiState(),
    )
    val state: StateFlow<SignInUiState> = _state.asStateFlow()

    /** 同步那一路没读到时的兜底。仍然要排在首刷之前。 */
    suspend fun restoreCached() {
        if (seeded != null) return
        val cache = repository.readCached() ?: return
        _state.value = SignInUiState(
            status = cache.toStatus(serverDateKey(currentEpochSeconds())),
            available = true,
        )
    }

    /**
     * 有凭证就拉看板，并且**今天还没自动签过就顺手签到**、**有可领的就顺手领奖励**。
     * 没凭证就把卡片收起（清掉缓存），不要留着上一个号的签到状态。
     *
     * @param autoSign 开关关掉时只拉看板，一个签到请求都不发。
     * @param autoClaimTask 开关关掉时连任务中心都不查。
     */
    fun refresh(
        cookie: MiniProgramCredential?,
        autoSign: Boolean = true,
        autoClaimTask: Boolean = true,
    ) {
        if (cookie == null) {
            _state.value = SignInUiState()
            scope.launch { repository.clearCache() }
            return
        }
        scope.launch {
            _state.value = _state.value.copy(loading = true, error = null)
            val today = serverDateKey(currentEpochSeconds())
            val mark = "$today|${cookie.openid}"
            try {
                val outcome = if (autoSign && repository.autoMark() != mark) {
                    repository.sign(cookie)
                } else {
                    // 今天已经自动试过了：只刷看板，不再打签到接口
                    SignInOutcome.AlreadySigned(repository.load(cookie, _state.value.status))
                }
                // 只在真的走完这一轮才记标记：失败了下次开 app 还要再试一次
                if (autoSign) repository.markAutoDone(mark)

                var status = outcome.status
                // 这一轮真的签到成功了吗。只有它才触发 Snackbar ——
                // 「之前已经签到成功（并缓存结果）」的项目不该每天再念一遍，
                // 所以后面领到的任务奖励只在**同一轮刚签上**时并进那条提示里。
                val signedNow = outcome is SignInOutcome.Signed
                val gains = mutableListOf<String>()
                if (outcome is SignInOutcome.Signed) {
                    gains += if (outcome.reward.isBlank()) {
                        "已签到"
                    } else {
                        "已签到，获得 ${outcome.reward}"
                    }
                }
                if (autoClaimTask) {
                    val claimed = runCatching {
                        repository.claimTaskRewards(cookie, repository.claimedTaskIds(mark))
                    }.getOrDefault(emptyMap())
                    if (claimed.isNotEmpty()) {
                        repository.markTaskClaimed(mark, claimed.keys)
                        // 积分涨了，再拉一次把新数字带回来；拉失败就先用旧的，不整个打没
                        status = runCatching { repository.load(cookie, status) }.getOrDefault(status)
                        if (signedNow) gains += "已领取 ${claimed.values.joinToString("、")}"
                    }
                }
                applyOutcome(SignInOutcome.AlreadySigned(status))
                if (gains.isNotEmpty()) {
                    celebrationBus.claim(MINIPROGRAM_SIGNIN_NAME, gains.joinToString("；"))
                }
            } catch (e: Throwable) {
                // 拉失败要留着上一份：一次抖动把卡片打回"需要登录"比慢更难受。
                // 也不写去重标记，下次开 app 还有机会自动签到。
                _state.value = _state.value.copy(
                    loading = false,
                    signing = false,
                    error = describeSyncError(e),
                )
            }
        }
    }

    /** 手动签到。二级页那个按钮走这里，忽略"今天已自动试过"的标记。 */
    fun signNow(cookie: MiniProgramCredential?) {
        val active = cookie ?: return
        scope.launch {
            _state.value = _state.value.copy(signing = true, error = null)
            try {
                val outcome = repository.sign(active)
                applyOutcome(outcome)
                repository.markAutoDone("${serverDateKey(currentEpochSeconds())}|${active.openid}")
                // 手动点「立即签到」也只在这一下真的签上时提示 —— 服务端说已经签过就什么都不说
                if (outcome is SignInOutcome.Signed) {
                    celebrationBus.claim(
                        MINIPROGRAM_SIGNIN_NAME,
                        if (outcome.reward.isBlank()) "已签到" else "已签到，获得 ${outcome.reward}",
                    )
                }
            } catch (e: Throwable) {
                _state.value = _state.value.copy(
                    signing = false,
                    error = describeSyncError(e),
                )
            }
        }
    }

    private suspend fun applyOutcome(outcome: SignInOutcome) {
        _state.value = _state.value.copy(
            status = outcome.status,
            available = true,
            loading = false,
            signing = false,
            error = null,
        )
        repository.writeCache(outcome.status)
    }

    /** 登出：缓存和去重标记一起清，换号登录时才不会跳过自动签到。 */
    fun clear() {
        _state.value = SignInUiState()
        scope.launch { repository.clearCache() }
    }

    fun close() {
        scope.cancel()
    }

    companion object {
        /** 宿主在 `setContent` 之前预热存储后，同步读缓存用的键。 */
        const val CACHE_KEY = StoreKey.SIGNIN_CACHE
    }
}

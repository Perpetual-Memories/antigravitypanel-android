package com.nzd.antigravitypanel.ui.signin

import com.nzd.antigravitypanel.data.credential.HarCredentialScanner
import com.nzd.antigravitypanel.data.credential.SignInCredentialKind
import com.nzd.antigravitypanel.data.qq.QqApiException
import com.nzd.antigravitypanel.data.qq.QqClaimOutcome
import com.nzd.antigravitypanel.data.qq.QqCredential
import com.nzd.antigravitypanel.data.qq.QqCredentialException
import com.nzd.antigravitypanel.data.qq.QqGameCenterApi
import com.nzd.antigravitypanel.data.qq.QqGiftCacheCodec
import com.nzd.antigravitypanel.data.qq.QqGiftRepository
import com.nzd.antigravitypanel.data.qq.QqNoBoundRoleException
import com.nzd.antigravitypanel.data.qq.QqProtocolException
import com.nzd.antigravitypanel.data.qq.QqRequestException
import com.nzd.antigravitypanel.data.qq.QqWeeklySignIn
import com.nzd.antigravitypanel.data.qq.toStatus
import com.nzd.antigravitypanel.data.store.KeyValueStore
import com.nzd.antigravitypanel.data.store.StoreKey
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

data class QqGiftUiState(
    val status: QqWeeklySignIn = QqWeeklySignIn(),
    /** 有没有填过 QQ 凭证。没填时整块 UI 是"去绑定"的引导，不是错误。 */
    val bound: Boolean = false,
    /** 手上有一份能看的数字（本次拉到的或缓存）。 */
    val available: Boolean = false,
    val loading: Boolean = false,
    /** 正在打领取接口。 */
    val claiming: Boolean = false,
    val error: String? = null,
    /**
     * 已保存的凭证原文，弹层里回显用。
     *
     * 单独存一份而不是让 UI 再去读存储：弹层要"打开即显示当前值"，
     * 走 suspend 的话第一帧是空的，用户会以为凭证丢了。
     */
    val credentialRaw: String = "",
    /**
     * 弹层右上角菜单里「打开 Reqable」要启动的深度链接。
     *
     * 空串 = 还没设过。它和凭证无关（设备级），所以 `bound` 为假时照样保留。
     */
    val deepLinkReqable: String = "",
    /** 同上，「打开 QQ游戏中心」那条。 */
    val deepLinkGameCenter: String = "",
)

/**
 * 游戏中心周签到礼包。
 *
 * 和小程序签到是**两套独立的东西**：另一张凭证（QQ 登录 cookie）、另一个域名、
 * 另一套接口。所以单独一个 ViewModel，不塞进 `SignInViewModel`——
 * 混在一起会让"没绑 QQ"和"没填小程序 cookie"这两种状态互相污染。
 */
class QqGiftViewModel(
    private val store: KeyValueStore,
    api: QqGameCenterApi = QqGameCenterApi(),
    /**
     * 冷启动同步读到的缓存原文。走 suspend 的话第一帧早就画完了，
     * 概览那块会先闪一帧"未绑定"。
     */
    cachedSeed: String? = null,
    /**
     * 冷启动同步读到的**凭证原文**（`StoreKey.QQ_COOKIE_RAW`）。
     *
     * ⚠️ 只带 [cachedSeed] 不够：绑没绑凭证是 `bound`，而它不在缓存里
     * （缓存只存状态数字）。少了这一路，冷启动第一帧会先摆一句「需要 QQ 登录凭证」，
     * 等 `restore()` 协程跑完才跳成真实数字 —— 明明缓存是好的，却闪一下"没绑"。
     */
    credentialSeed: String? = null,
    /**
     * 冷启动同步读到的两条深度链接。理由同 [credentialSeed]：弹层右上角那颗菜单
     * 第一帧就该能判"设没设过"，走 suspend 会先闪一次"还没设定"。
     */
    reqableLinkSeed: String? = null,
    gameCenterLinkSeed: String? = null,
) {
    private val repository = QqGiftRepository(api, store)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val celebrationBus = SignInCelebrationBus()

    /** 这一轮真的领到了才发一条，概览页统一弹 Snackbar。 */
    val celebrations: Flow<SignInCelebration> = celebrationBus.events

    private val seeded = cachedSeed?.let { QqGiftCacheCodec.decode(it) }?.toStatus()
    private val seededBound = !credentialSeed.isNullOrBlank()
    private val seededLinks = reqableLinkSeed.orEmpty() to gameCenterLinkSeed.orEmpty()

    private val _state = MutableStateFlow(
        seeded?.let {
            QqGiftUiState(
                status = it,
                // 缓存摆在这里就是为了"第一帧就有结论"，bound 也必须在这一帧给出
                bound = seededBound,
                available = true,
                credentialRaw = credentialSeed.orEmpty(),
                deepLinkReqable = seededLinks.first,
                deepLinkGameCenter = seededLinks.second,
            )
        } ?: QqGiftUiState(
            bound = seededBound,
            credentialRaw = credentialSeed.orEmpty(),
            deepLinkReqable = seededLinks.first,
            deepLinkGameCenter = seededLinks.second,
        ),
    )
    val state: StateFlow<QqGiftUiState> = _state.asStateFlow()

    /** 同步那一路没读到时的兜底。仍然要排在首刷之前。 */
    suspend fun restore() {
        // 深度链接是设备级设置，和凭证/缓存都没关系：不管走哪条分支都要读出来，
        // 否则冷启动后弹层里的菜单会以为"还没设定"。
        val links = readDeepLinks()
        if (seeded != null && _state.value.bound) {
            _state.value = _state.value.copy(
                deepLinkReqable = links.first,
                deepLinkGameCenter = links.second,
            )
            return
        }
        val credential = repository.readCredential()
        if (seeded != null) {
            _state.value = _state.value.copy(
                bound = credential != null,
                credentialRaw = credential?.raw.orEmpty(),
                deepLinkReqable = links.first,
                deepLinkGameCenter = links.second,
            )
            return
        }
        val cache = repository.readCached()
        _state.value = QqGiftUiState(
            status = cache?.toStatus() ?: QqWeeklySignIn(),
            bound = credential != null,
            available = cache != null,
            credentialRaw = credential?.raw.orEmpty(),
            deepLinkReqable = links.first,
            deepLinkGameCenter = links.second,
        )
    }

    /**
     * 保存两条深度链接。空串表示"清掉这一项"，打开时只提示去设定。
     *
     * 写失败也不抛：这两条只是快捷方式，丢了顶多再填一次，不该在弹层里炸红字。
     */
    suspend fun saveDeepLinks(reqable: String, gameCenter: String) {
        val r = reqable.trim()
        val g = gameCenter.trim()
        runCatching { store.write(StoreKey.QQ_DEEPLINK_REQABLE, r) }
        runCatching { store.write(StoreKey.QQ_DEEPLINK_GAME_CENTER, g) }
        _state.value = _state.value.copy(deepLinkReqable = r, deepLinkGameCenter = g)
    }

    private suspend fun readDeepLinks(): Pair<String, String> {
        val reqable = runCatching { store.read(StoreKey.QQ_DEEPLINK_REQABLE) }.getOrNull().orEmpty()
        val gameCenter =
            runCatching { store.read(StoreKey.QQ_DEEPLINK_GAME_CENTER) }.getOrNull().orEmpty()
        return reqable to gameCenter
    }

    /**
     * 只重读凭证（不发请求）。
     *
     * 给「导入数据」用：[restore] 在"缓存和凭证都已就位"时会直接返回，
     * 而导入之后存储里的凭证已经换了 —— 不重读的话卡片还挂着上一个号的绑定状态，
     * 直到下一次刷新（刷新要发网络请求，离线迁移时根本发不出去）。
     */
    suspend fun reloadCredential() {
        val credential = repository.readCredential()
        _state.value = _state.value.copy(
            bound = credential != null,
            credentialRaw = credential?.raw.orEmpty(),
        )
    }

    /**
     * 拉状态。开了自动领取就顺手领——但要先看去重标记，同一天只试一次。
     *
     * 没绑凭证时什么都不做（也不报错）：这块是实验性功能，不该在没配置的时候刷存在感。
     */
    fun refresh(autoClaim: Boolean) {
        scope.launch {
            val credential = repository.readCredential()
            if (credential == null) {
                _state.value = _state.value.copy(bound = false, loading = false, error = null)
                return@launch
            }
            _state.value = _state.value.copy(bound = true, loading = true, error = null)

            val today = serverDateKey(currentEpochSeconds())
            val mark = "$today|${credential.uin}"
            val shouldClaim = autoClaim && repository.autoMark() != mark

            try {
                val outcome = if (shouldClaim) repository.claim(credential) else null
                if (outcome != null) {
                    apply(outcome.status)
                    // 只在真跑完这一轮才记标记：失败了下次开 app 还能再试
                    repository.markAutoDone(mark)
                    // 只有「真的调了领取接口」才提示。NothingToClaim 说明今天早就领过了，
                    // 那句提示不该每天开 app 都念一遍。
                    if (outcome is QqClaimOutcome.Claimed) {
                        celebrationBus.claim(
                            QQ_GIFT_SIGNIN_NAME,
                            "已领取 ${outcome.status.todayReward.ifBlank { "周签到礼包" }}",
                        )
                    }
                } else {
                    apply(repository.load(credential))
                }
            } catch (e: Throwable) {
                // 拉失败要留着上一份：一次抖动把这块打回"未绑定"比慢更难受
                _state.value = _state.value.copy(
                    loading = false,
                    claiming = false,
                    error = describeQqError(e),
                )
            }
        }
    }

    /** 手动领取。忽略自动领取的开关与去重标记——用户点了就是要点。 */
    fun claim() {
        scope.launch {
            val credential = repository.readCredential() ?: return@launch
            _state.value = _state.value.copy(claiming = true, error = null)
            try {
                val outcome = repository.claim(credential)
                apply(outcome.status)
                // 「现在没有可领的」不提示：签到没成功，不该占一条 Snackbar。
                if (outcome is QqClaimOutcome.Claimed) {
                    celebrationBus.claim(
                        QQ_GIFT_SIGNIN_NAME,
                        "已领取 ${outcome.status.todayReward.ifBlank { "周签到礼包" }}",
                    )
                }
                repository.markAutoDone("${serverDateKey(currentEpochSeconds())}|${credential.uin}")
            } catch (e: Throwable) {
                _state.value = _state.value.copy(
                    claiming = false,
                    error = describeQqError(e),
                )
            }
        }
    }

    private suspend fun apply(status: QqWeeklySignIn) {
        _state.value = _state.value.copy(
            status = status,
            available = true,
            loading = false,
            claiming = false,
            error = null,
        )
        repository.writeCache(status)
    }

    /** 保存 QQ 凭证并立刻拉一次。返回 null 表示解析失败。 */
    suspend fun saveCredential(raw: String): QqCredential? {
        val credential = runCatching { repository.saveCredential(raw) }.getOrNull()
        if (credential == null) {
            _state.value = _state.value.copy(error = "这段 cookie 里找不到 uin 或 p_skey")
            return null
        }
        _state.value = _state.value.copy(
            bound = true,
            error = null,
            credentialRaw = credential.raw,
        )
        refresh(autoClaim = false)
        return credential
    }

    /**
     * 从抓包文件（HAR）里认 QQ 凭证，认到就直接存并拉一次。
     *
     * 三种失败分开说，因为它们指向的动作完全不同：
     * 文件不是 HAR（选错文件）、是 HAR 但没有游戏中心的请求（抓错页面）、
     * 有请求但 cookie 里缺字段（抓对了但登录态那一项没带上）。
     */
    suspend fun importFromHar(text: String) {
        val scan = HarCredentialScanner.scan(text)
        if (!scan.looksLikeHar) {
            _state.value = _state.value.copy(error = "这个文件读不出 HAR 结构，换一份抓包文件试试")
            return
        }
        val raw = scan.raw(SignInCredentialKind.QQ_GIFT)
        if (raw == null) {
            _state.value = _state.value.copy(
                error = "这份 HAR 里没有游戏中心的请求，要在游戏中心里抓一次",
            )
            return
        }
        if (saveCredential(raw) == null) {
            _state.value = _state.value.copy(
                error = "HAR 里有游戏中心的请求，但那段 cookie 里缺 uin 或 p_skey",
            )
        }
    }

    suspend fun clearCredential() {
        repository.clearCredential()
        // 清凭证只清这一块的绑定状态；深度链接是设备级设置，不能被顺手抹掉
        _state.value = QqGiftUiState(
            deepLinkReqable = _state.value.deepLinkReqable,
            deepLinkGameCenter = _state.value.deepLinkGameCenter,
        )
    }

    fun close() {
        scope.cancel()
    }

    companion object {
        const val CACHE_KEY = StoreKey.QQ_GIFT_CACHE
    }
}

/**
 * 错误文案。QQ 这边的凭证比小程序那串更容易过期——重新登录 QQ 就会失效，
 * 所以过期要说清楚该去干什么，不能只说"请求失败"。
 */
internal fun describeQqError(e: Throwable): String = when (e) {
    is QqCredentialException -> "QQ 凭证不对：${e.message}"
    is QqNoBoundRoleException -> e.message ?: "还没绑定游戏角色"
    is QqApiException -> "游戏中心返回错误 ${e.code}：${e.msg ?: "没有说明"}" +
        if (e.code == 4 || e.code == 10000) "（多半是 QQ 登录态过期了，重新抓一次）" else ""

    is QqProtocolException -> "接口结构变了，可能官方升级了：${e.message}"
    is QqRequestException -> e.message ?: "网络请求失败"
    else -> e.message?.takeIf { it.isNotBlank() } ?: "没拿到游戏中心的数据"
}

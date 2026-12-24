package com.nzd.antigravitypanel.data.yyb

import com.nzd.antigravitypanel.data.config.RemoteConfig
import com.nzd.antigravitypanel.util.currentEpochMillis
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 微信二维码登录状态机；每次 start/refresh 都创建一个全新的内存协议运行时。
 *
 * 计时逻辑照 PC 端反重力数据面板（2.0.3 登录页）：
 * - 二维码有效期 120s；到期且仍在等待扫描/已扫描时转为「二维码已失效」；
 * - 每次出新码同时开始 45s「换一张」冷却；
 * - 倒计时与冷却由独立 ticker 驱动，不会因为 Go 长轮询阻塞 35–40s 而冻住。
 */
class YybLoginRepository(
    private val engineFactory: suspend () -> YybLoginEngine,
    private val exchange: GameCodeExchanger,
    private val configProvider: () -> RemoteConfig,
    private val scope: CoroutineScope,
    private val qrValidityMillis: Long = YYB_QR_VALIDITY_MILLIS,
    private val refreshCooldownMillis: Long = YYB_REFRESH_COOLDOWN_MILLIS,
    private val countdownTickMillis: Long = 1_000L,
    private val nowMillis: () -> Long = ::currentEpochMillis,
) {
    private val _state = MutableStateFlow(YybLoginUiState())
    val state: StateFlow<YybLoginUiState> = _state.asStateFlow()

    private var runJob: Job? = null
    private var countdownJob: Job? = null
    private var engine: YybLoginEngine? = null

    /** 首次进入页面 / 重新开始：立即取码，并一次性启动 120s 有效期与 45s 换码冷却。 */
    fun start() {
        beginNewQr()
    }

    /**
     * 「换一张」：与 PC 的 canRefresh 一致——冷却未结束、正在取码/授权/换票或已成功时忽略。
     * 冷却由倒计时 ticker 每秒递减，按钮在冷到 0 后自动变为可点。
     */
    fun refresh() {
        if (!_state.value.canRefresh) return
        beginNewQr()
    }

    private fun beginNewQr() {
        stopRun()
        stopCountdown()
        _state.value = YybLoginUiState(stage = YybLoginStage.LOADING_QR)
        runJob = scope.launch { run() }
    }

    private suspend fun run() {
        var sessionId: String? = null
        var runningEngine: YybLoginEngine? = null
        try {
            val activeEngine = engineFactory()
            runningEngine = activeEngine
            engine = activeEngine
            val qr = activeEngine.createQr()
            sessionId = qr.id
            val issuedAt = nowMillis()
            val expiresAt = issuedAt + qrValidityMillis
            val cooldownUntil = issuedAt + refreshCooldownMillis
            _state.value = YybLoginUiState(
                stage = YybLoginStage.WAITING_SCAN,
                qr = qr,
                secondsLeft = ceilSeconds(expiresAt - issuedAt),
                cooldownSecondsLeft = ceilSeconds(cooldownUntil - issuedAt),
            )
            startCountdown(qr.id, activeEngine, expiresAt, cooldownUntil)

            while (currentCoroutineContext().isActive) {
                // 到期由 ticker 落成 EXPIRED；换码后 qr.id 会变，旧结果一律不再写状态。
                if (_state.value.stage == YybLoginStage.EXPIRED || _state.value.qr?.id != qr.id) return
                val poll = activeEngine.poll(qr.id)
                if (_state.value.stage == YybLoginStage.EXPIRED || _state.value.qr?.id != qr.id) return
                when (poll.status) {
                    "pending" -> Unit
                    "scanned" -> _state.update {
                        if (it.qr?.id == qr.id) it.copy(stage = YybLoginStage.SCANNED) else it
                    }
                    "authorized" -> {
                        _state.update {
                            if (it.qr?.id == qr.id) it.copy(stage = YybLoginStage.AUTHORIZING) else it
                        }
                        val code = activeEngine.confirmAndGetCode(qr.id, configProvider().miniProgramAppId)
                        if (_state.value.qr?.id != qr.id) return
                        _state.update {
                            if (it.qr?.id == qr.id) it.copy(stage = YybLoginStage.EXCHANGING) else it
                        }
                        val cookie = exchange.exchange(code, configProvider())
                        if (!currentCoroutineContext().isActive) return
                        _state.update {
                            if (it.qr?.id == qr.id) {
                                it.copy(
                                    stage = YybLoginStage.SUCCESS,
                                    resultCookie = cookie,
                                    error = null,
                                )
                            } else {
                                it
                            }
                        }
                        return
                    }
                    "expired" -> {
                        _state.update {
                            if (it.qr?.id == qr.id) it.copy(stage = YybLoginStage.EXPIRED) else it
                        }
                        return
                    }
                    "cancelled" -> {
                        _state.update {
                            if (it.qr?.id == qr.id) it.copy(stage = YybLoginStage.CANCELLED) else it
                        }
                        return
                    }
                    else -> {
                        _state.update {
                            if (it.qr?.id == qr.id) {
                                it.copy(
                                    stage = YybLoginStage.FAILED,
                                    error = "微信返回了未知扫码状态（${poll.errCode ?: poll.status}）",
                                )
                            } else {
                                it
                            }
                        }
                        return
                    }
                }
            }
        } catch (t: CancellationException) {
            throw t
        } catch (t: Throwable) {
            // stop()/close()/cancel() 会先取消本协程再关闭 Go 引擎；Go 侧阻塞中的长轮询
            // 不响应 Kotlin 取消，而是带着 "context canceled" 抛回普通异常。此刻协程已
            // 处于取消态，不能再把状态覆盖成 FAILED，否则退出页面的淡出动画里会闪出
            // 一行红字 Get "https://long.open.weixin.qq.com/...": context canceled。
            if (!currentCoroutineContext().isActive) return
            val current = _state.value
            // 换码后旧协程迟到的异常不能盖掉新二维码的状态。
            if (sessionId != null && current.qr?.id != sessionId) return
            // 二维码到期时 ticker 会 cancel Go 会话，阻塞中的长轮询因此抛普通异常；
            // 这不是登录失败，保持 EXPIRED（不要让页面又闪一行红字）。
            if (current.stage == YybLoginStage.EXPIRED) return
            _state.update {
                if (it.qr?.id != sessionId) {
                    it
                } else {
                    it.copy(
                        stage = YybLoginStage.FAILED,
                        error = t.message?.lineSequence()?.firstOrNull().orEmpty().ifBlank { "登录失败，请重试" },
                        resultCookie = null,
                    )
                }
            }
        } finally {
            // 用本次运行自己的引用：旧任务迟到的 finally 不能关掉下一次 start 的新引擎。
            sessionId?.let { id -> runningEngine?.cancel(id) }
            runningEngine?.close()
            if (engine === runningEngine) engine = null
        }
    }

    /** 独立于轮询的倒计时/冷却 ticker；ticker 由仓库 scope 托管，直到两段计时都结束或被取消。 */
    private fun startCountdown(
        qrId: String,
        activeEngine: YybLoginEngine,
        expiresAt: Long,
        cooldownUntil: Long,
    ) {
        countdownJob?.cancel()
        countdownJob = scope.launch {
            while (isActive) {
                val now = nowMillis()
                val secondsLeft = ceilSeconds(expiresAt - now)
                val cooldownLeft = ceilSeconds(cooldownUntil - now)
                if (_state.value.qr?.id != qrId) return@launch
                var expiredNow = false
                _state.update { current ->
                    if (current.qr?.id != qrId) return@update current
                    val expiring = secondsLeft <= 0 &&
                        (current.stage == YybLoginStage.WAITING_SCAN || current.stage == YybLoginStage.SCANNED)
                    if (expiring) expiredNow = true
                    current.copy(
                        stage = if (expiring) YybLoginStage.EXPIRED else current.stage,
                        secondsLeft = secondsLeft,
                        cooldownSecondsLeft = cooldownLeft,
                    )
                }
                if (expiredNow) {
                    // 到期立即掐断还在阻塞的 Go 长轮询；错误路径会因 stage==EXPIRED 被忽略。
                    activeEngine.cancel(qrId)
                }
                if (secondsLeft <= 0 && cooldownLeft <= 0) return@launch
                delay(countdownTickMillis)
            }
        }
    }

    fun cancel() {
        stopRun()
        stopCountdown()
        _state.update {
            it.copy(
                stage = YybLoginStage.CANCELLED,
                resultCookie = null,
                error = null,
            )
        }
    }

    fun close() {
        stopRun()
        stopCountdown()
        _state.value = YybLoginUiState()
    }

    private fun stopRun() {
        runJob?.cancel()
        runJob = null
        engine?.close()
        engine = null
    }

    private fun stopCountdown() {
        countdownJob?.cancel()
        countdownJob = null
    }

    private fun ceilSeconds(remainingMillis: Long): Int {
        if (remainingMillis <= 0) return 0
        return ((remainingMillis + 999L) / 1000L).toInt()
    }
}

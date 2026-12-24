package com.nzd.antigravitypanel.data.yyb

/** OOBE 与扫码页统一使用的功能名称。 */
const val YYB_LOGIN_TITLE = "微信扫码登录(Beta)-使用应用宝PC渠道"

/** PC 端反重力数据面板 2.0.3 的二维码有效期（kN=120s）与换码冷却（AN=45s）。 */
const val YYB_QR_VALIDITY_MILLIS = 120_000L
const val YYB_REFRESH_COOLDOWN_MILLIS = 45_000L

/** 微信返回的二维码图片和本地会话标识。图片不能由 UUID 自行重建。 */
data class YybQrSession(
    val id: String,
    val imageBytes: ByteArray,
)

data class YybPollResult(
    val status: String,
    val errCode: Int? = null,
)

/**
 * GoMobile 协议层边界。这里有意只暴露一次性 code，不把 login_buffer、刷新令牌、
 * PSK 或应用宝 Cookie 交给 Compose/UI。
 */
interface YybLoginEngine {
    suspend fun createQr(): YybQrSession
    suspend fun poll(sessionId: String): YybPollResult
    suspend fun confirmAndGetCode(sessionId: String, appId: String): String
    fun cancel(sessionId: String)
    fun close()
}

expect suspend fun createYybLoginEngine(): YybLoginEngine

enum class YybLoginStage {
    IDLE,
    LOADING_QR,
    WAITING_SCAN,
    SCANNED,
    AUTHORIZING,
    EXCHANGING,
    SUCCESS,
    EXPIRED,
    CANCELLED,
    FAILED,
}

data class YybLoginUiState(
    val stage: YybLoginStage = YybLoginStage.IDLE,
    val qr: YybQrSession? = null,
    val error: String? = null,
    /** 仅在成功后短暂存在；宿主保存并关闭浮层后立即清空。 */
    val resultCookie: String? = null,
    /** 二维码剩余有效秒数（向上取整；0 表示已到期/无有效码）。 */
    val secondsLeft: Int = 0,
    /** 「换一张」的 45s 冷却剩余秒数（向上取整；0 表示冷却结束）。 */
    val cooldownSecondsLeft: Int = 0,
) {
    /** 取码/授权/换票过程中或已成功时不允许换码（对齐 PC 的 canRefresh 判定）。 */
    val refreshBlockedByStage: Boolean
        get() = stage == YybLoginStage.IDLE ||
            stage == YybLoginStage.LOADING_QR ||
            stage == YybLoginStage.AUTHORIZING ||
            stage == YybLoginStage.EXCHANGING ||
            stage == YybLoginStage.SUCCESS

    val canRefresh: Boolean
        get() = !refreshBlockedByStage && cooldownSecondsLeft <= 0
}

/** 倒计时文案：与 PC 一致显示为 `m:ss`（例如 120 秒 → `2:00`）。 */
fun formatYybCountdown(seconds: Int): String {
    val total = seconds.coerceAtLeast(0)
    val minutes = total / 60
    val rest = total % 60
    return "$minutes:${rest.toString().padStart(2, '0')}"
}

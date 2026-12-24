package com.nzd.antigravitypanel

import com.nzd.antigravitypanel.data.config.RemoteConfig
import com.nzd.antigravitypanel.data.remote.ProtocolException
import com.nzd.antigravitypanel.data.yyb.GameCodeExchanger
import com.nzd.antigravitypanel.data.yyb.YYB_QR_VALIDITY_MILLIS
import com.nzd.antigravitypanel.data.yyb.YYB_REFRESH_COOLDOWN_MILLIS
import com.nzd.antigravitypanel.data.yyb.YybLoginEngine
import com.nzd.antigravitypanel.data.yyb.YybLoginRepository
import com.nzd.antigravitypanel.data.yyb.YybLoginStage
import com.nzd.antigravitypanel.data.yyb.YybPollResult
import com.nzd.antigravitypanel.data.yyb.YybQrSession
import com.nzd.antigravitypanel.data.yyb.formatYybCountdown
import com.nzd.antigravitypanel.data.yyb.parseCodeToSessionCookie
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class YybLoginTest {
    @Test
    fun codeToSessionBuildsPcCompatibleWechatCookie() {
        val response = """
            {"iRet":0,"jData":{"data":{
              "openid":"open-id","access_token":"access","token_v2":"token-v2",
              "session_token":"session","lastaccesstime":1234567890,"unionid":"union"
            }}}
        """.trimIndent()
        assertEquals(
            "openid=open-id; acctype=mini; appid=wx4e8cbe4fb0eca54c; " +
                "ieg_ams_token=access; ieg_ams_token_v2=token-v2; " +
                "ieg_ams_session_token=session; ieg_ams_token_time=1234567890; unionid=union",
            parseCodeToSessionCookie(response, "wx4e8cbe4fb0eca54c"),
        )
    }

    @Test
    fun codeToSessionRejectsBusinessErrorAndMissingSession() {
        assertFailsWith<ProtocolException> {
            parseCodeToSessionCookie("""{"iRet":101,"sMsg":"请先登录"}""", "app")
        }
        assertFailsWith<ProtocolException> {
            parseCodeToSessionCookie(
                """{"jData":{"openid":"open-id","access_token":"access"}}""",
                "app",
            )
        }
    }

    @Test
    fun repositoryRunsAuthorizedSessionThroughCodeExchange() = runBlocking {
        val engine = FakeEngine()
        val repository = YybLoginRepository(
            engineFactory = { engine },
            exchange = GameCodeExchanger { code, config ->
                assertEquals("one-time-code", code)
                assertEquals("wx4e8cbe4fb0eca54c", config.miniProgramAppId)
                "openid=open-id; acctype=mini; appid=wx4e8cbe4fb0eca54c; ieg_ams_session_token=session"
            },
            configProvider = { RemoteConfig() },
            scope = this,
        )
        repository.start()
        val result = withTimeout(2_000) {
            repository.state.first { it.stage == YybLoginStage.SUCCESS }
        }
        assertEquals("session", result.resultCookie?.substringAfterLast("="))
        assertEquals("wx4e8cbe4fb0eca54c", engine.requestedAppId)
        assertTrue(engine.closed)
        repository.close()
    }

    @Test
    fun repositorySurfacesRateLimitMessageFromEngine() = runBlocking {
        val engine = object : YybLoginEngine {
            override suspend fun createQr(): YybQrSession =
                throw IllegalStateException("操作过于频繁，已被微信风控暂时限制，请 4 分 58 秒后再试")

            override suspend fun poll(sessionId: String): YybPollResult = error("should not poll")
            override suspend fun confirmAndGetCode(sessionId: String, appId: String): String = error("should not confirm")
            override fun cancel(sessionId: String) = Unit
            override fun close() = Unit
        }
        val repository = YybLoginRepository(
            engineFactory = { engine },
            exchange = GameCodeExchanger { _, _ -> error("should not exchange") },
            configProvider = { RemoteConfig() },
            scope = this,
        )
        repository.start()
        val failed = withTimeout(2_000) {
            repository.state.first { it.stage == YybLoginStage.FAILED }
        }
        assertEquals("操作过于频繁，已被微信风控暂时限制，请 4 分 58 秒后再试", failed.error)
        repository.close()
    }

    @Test
    fun closeWhileLongPollBlockedDoesNotSurfaceContextCanceled() {
        exitWhileLongPollBlocked(cancelInsteadOfClose = false)
    }

    @Test
    fun cancelWhileLongPollBlockedDoesNotSurfaceContextCanceled() {
        exitWhileLongPollBlocked(cancelInsteadOfClose = true)
    }

    /**
     * 复现历史 bug：Go 侧长轮询在 ctx 取消后抛出普通异常（带 "context canceled"），
     * 不是 CancellationException；退出页面时 run() 的 catch 不能把它当成登录失败。
     */
    private fun exitWhileLongPollBlocked(cancelInsteadOfClose: Boolean) = runBlocking {
        val pollStarted = CountDownLatch(1)
        val releasePoll = CountDownLatch(1)
        val engine = object : YybLoginEngine {
            override suspend fun createQr(): YybQrSession =
                YybQrSession("qr-session", byteArrayOf(1, 2, 3))

            override suspend fun poll(sessionId: String): YybPollResult = withContext(Dispatchers.IO) {
                pollStarted.countDown()
                releasePoll.await(2, TimeUnit.SECONDS)
                throw IllegalStateException(
                    "Get \"https://long.open.weixin.qq.com/connect/l/qrconnect?uuid=test\": context canceled",
                )
            }

            override suspend fun confirmAndGetCode(sessionId: String, appId: String): String =
                error("unexpected confirm")

            override fun cancel(sessionId: String) = Unit

            override fun close() {
                // 与 Go 引擎一致：close 取消 ctx，让阻塞中的长轮询立刻返回。
                releasePoll.countDown()
            }
        }
        val repository = YybLoginRepository(
            engineFactory = { engine },
            exchange = GameCodeExchanger { _, _ -> error("unexpected exchange") },
            configProvider = { RemoteConfig() },
            scope = this,
        )
        repository.start()
        // 先挂起等待状态，让 scope.launch 里的 run() 真正跑起来进入长轮询。
        withTimeout(2_000) { repository.state.first { it.stage == YybLoginStage.WAITING_SCAN } }
        assertTrue(pollStarted.await(2, TimeUnit.SECONDS))

        if (cancelInsteadOfClose) repository.cancel() else repository.close()
        val expectedStage = if (cancelInsteadOfClose) YybLoginStage.CANCELLED else YybLoginStage.IDLE
        assertEquals(expectedStage, repository.state.value.stage)
        // 给被取消的 run() 协程留出恢复时间：修复前这里会被 catch 改写成 FAILED + 红字。
        delay(200)
        assertEquals(expectedStage, repository.state.value.stage)
        assertNull(repository.state.value.error)
    }

    @Test
    fun countdownMatchesPcTwoMinuteAnd45SecondConstants() {
        assertEquals(120_000L, YYB_QR_VALIDITY_MILLIS)
        assertEquals(45_000L, YYB_REFRESH_COOLDOWN_MILLIS)
        assertEquals("2:00", formatYybCountdown(120))
        assertEquals("1:05", formatYybCountdown(65))
        assertEquals("0:59", formatYybCountdown(59))
        assertEquals("0:00", formatYybCountdown(0))
        assertEquals("0:00", formatYybCountdown(-3))
    }

    @Test
    fun qrExpiresAfterValidityWithoutSurfacingNetworkError() = runBlocking {
        var cancelCalled = false
        val pollGate = CompletableDeferred<Unit>()
        val engine = object : YybLoginEngine {
            override suspend fun createQr(): YybQrSession =
                YybQrSession("qr-expire", byteArrayOf(1, 2))

            override suspend fun poll(sessionId: String): YybPollResult {
                pollGate.await()
                // 模拟 Go 长轮询被到期 ticker cancel 后抛回的普通异常。
                throw IllegalStateException(
                    "Get \"https://long.open.weixin.qq.com/connect/l/qrconnect?uuid=x\": context canceled",
                )
            }

            override suspend fun confirmAndGetCode(sessionId: String, appId: String): String =
                error("unexpected confirm")

            override fun cancel(sessionId: String) {
                cancelCalled = true
                pollGate.complete(Unit)
            }

            override fun close() = Unit
        }
        val repository = YybLoginRepository(
            engineFactory = { engine },
            exchange = GameCodeExchanger { _, _ -> error("unexpected exchange") },
            configProvider = { RemoteConfig() },
            scope = this,
            qrValidityMillis = 120,
            refreshCooldownMillis = 60,
            countdownTickMillis = 10,
        )
        repository.start()
        val waiting = withTimeout(1_000) {
            repository.state.first { it.stage == YybLoginStage.WAITING_SCAN }
        }
        assertEquals(1, waiting.secondsLeft)
        assertEquals(1, waiting.cooldownSecondsLeft)
        assertFalse(waiting.canRefresh)

        val expired = withTimeout(1_500) {
            repository.state.first { it.stage == YybLoginStage.EXPIRED }
        }
        assertEquals(0, expired.secondsLeft)
        assertTrue(cancelCalled, "expiry should cancel the blocking Go long poll")
        // 等被取消的长轮询异常走完 run() 的 catch/finally，确认状态仍是 EXPIRED 而不是 FAILED。
        delay(100)
        val after = repository.state.value
        assertEquals(YybLoginStage.EXPIRED, after.stage)
        assertNull(after.error)
        repository.close()
    }

    @Test
    fun refreshIsBlockedDuring45sCooldownAndRestartsSession() = runBlocking {
        var created = 0
        val factory: suspend () -> YybLoginEngine = {
            val id = "qr-${++created}"
            object : YybLoginEngine {
                override suspend fun createQr(): YybQrSession =
                    YybQrSession(id, byteArrayOf(1))

                override suspend fun poll(sessionId: String): YybPollResult = awaitCancellation()
                override suspend fun confirmAndGetCode(sessionId: String, appId: String): String =
                    error("unexpected confirm")

                override fun cancel(sessionId: String) = Unit
                override fun close() = Unit
            }
        }
        val repository = YybLoginRepository(
            engineFactory = factory,
            exchange = GameCodeExchanger { _, _ -> error("unexpected exchange") },
            configProvider = { RemoteConfig() },
            scope = this,
            qrValidityMillis = 5_000,
            refreshCooldownMillis = 120,
            countdownTickMillis = 10,
        )
        repository.start()
        val first = withTimeout(1_000) {
            repository.state.first { it.stage == YybLoginStage.WAITING_SCAN }
        }
        assertEquals("qr-1", first.qr?.id)
        assertEquals(1, created)
        assertFalse(first.canRefresh)

        // 冷却未结束：refresh 必须被忽略，不能新建二维码。
        repository.refresh()
        delay(30)
        assertEquals(1, created)

        val ready = withTimeout(1_000) {
            repository.state.first { it.qr?.id == "qr-1" && it.cooldownSecondsLeft == 0 }
        }
        assertTrue(ready.canRefresh)

        repository.refresh()
        val second = withTimeout(1_000) {
            repository.state.first { it.qr?.id == "qr-2" && it.stage == YybLoginStage.WAITING_SCAN }
        }
        assertEquals(2, created)
        assertEquals(1, second.cooldownSecondsLeft)
        assertFalse(second.canRefresh)
        repository.close()
    }

    private class FakeEngine : YybLoginEngine {
        var requestedAppId: String? = null
        var closed: Boolean = false

        override suspend fun createQr(): YybQrSession =
            YybQrSession("qr-session", byteArrayOf(1, 2, 3))

        override suspend fun poll(sessionId: String): YybPollResult =
            YybPollResult("authorized", 405)

        override suspend fun confirmAndGetCode(sessionId: String, appId: String): String {
            requestedAppId = appId
            return "one-time-code"
        }

        override fun cancel(sessionId: String) = Unit

        override fun close() {
            closed = true
        }
    }
}

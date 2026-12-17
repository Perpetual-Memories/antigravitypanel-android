package com.nzd.antigravitypanel

import com.nzd.antigravitypanel.data.settings.OnboardingConsent
import com.nzd.antigravitypanel.data.settings.UserSettings
import com.nzd.antigravitypanel.data.store.KeyValueStore
import com.nzd.antigravitypanel.data.store.StoreKey
import com.nzd.antigravitypanel.ui.theme.ColorMode
import com.nzd.antigravitypanel.ui.theme.monetToggledColorMode
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 首次启动引导的两块纯逻辑：
 * - 「版权及免责声明」同意状态（按版本号记录，没记录 / 版本低 = 要重新走引导）
 * - 引导「基础设置」页里 Monet / 模糊两个开关的取值口径
 */
class OnboardingConsentTest {

    private class FakeStore(
        initial: Map<String, String> = emptyMap(),
    ) : KeyValueStore {
        val map = LinkedHashMap<String, String>(initial)

        override suspend fun read(key: String): String? = map[key]

        override suspend fun write(key: String, value: String) {
            map[key] = value
        }

        override suspend fun remove(key: String) {
            map.remove(key)
        }

        override fun peek(key: String): String? = map[key]
    }

    @Test
    fun 没有记录时要走引导() {
        assertFalse(OnboardingConsent.hasAgreed(FakeStore()))
    }

    @Test
    fun 同意后落盘且立即可见() = runBlocking {
        val store = FakeStore()
        OnboardingConsent.agree(store)
        assertTrue(OnboardingConsent.hasAgreed(store))
        assertEquals(
            OnboardingConsent.CURRENT_VERSION.toString(),
            store.map[StoreKey.ONBOARDING_CONSENT_VERSION],
        )
        // 重启后同一份存储读出来仍是已同意
        assertTrue(OnboardingConsent.hasAgreed(FakeStore(store.map)))
    }

    @Test
    fun 旧版本记录必须重新同意_新版本记录也认() {
        val old = FakeStore(mapOf(StoreKey.ONBOARDING_CONSENT_VERSION to "0"))
        assertFalse(OnboardingConsent.hasAgreed(old))
        // 异常值（非数字）同样当作未同意，不能当成已同意放行
        assertFalse(
            OnboardingConsent.hasAgreed(
                FakeStore(mapOf(StoreKey.ONBOARDING_CONSENT_VERSION to "abc")),
            ),
        )
        // 高于当前版本的记录（降级安装）算已同意，避免反复弹引导
        val future = FakeStore(
            mapOf(StoreKey.ONBOARDING_CONSENT_VERSION to (OnboardingConsent.CURRENT_VERSION + 1).toString()),
        )
        assertTrue(OnboardingConsent.hasAgreed(future))
    }

    @Test
    fun 撤回后重新走引导() = runBlocking {
        val store = FakeStore()
        OnboardingConsent.agree(store)
        OnboardingConsent.revoke(store)
        assertFalse(OnboardingConsent.hasAgreed(store))
    }

    @Test
    fun 模糊开关默认开且会落盘() = runBlocking {
        val store = FakeStore()
        val settings = UserSettings(store)
        settings.restore()
        assertTrue(settings.blurEnabled.value)

        settings.setBlurEnabled(false)
        assertEquals("0", store.map[StoreKey.BLUR_ENABLED])
        assertFalse(settings.blurEnabled.value)

        // 冷启动重读存储：关掉的状态要保持，不能每重启一次就回到开
        val nextStore = FakeStore(store.map)
        val restored = UserSettings(nextStore)
        restored.restore()
        assertFalse(restored.blurEnabled.value)

        restored.setBlurEnabled(true)
        assertEquals("1", nextStore.map[StoreKey.BLUR_ENABLED])
        assertTrue(restored.blurEnabled.value)
    }

    @Test
    fun 没写过模糊键时按默认开处理() = runBlocking {
        val store = FakeStore(mapOf(StoreKey.BLUR_ENABLED to "1"))
        val settings = UserSettings(store)
        settings.restore()
        assertTrue(settings.blurEnabled.value)
        // 空存储也要回到默认开，不是被读成关
        val fresh = UserSettings(FakeStore())
        fresh.restore()
        assertTrue(fresh.blurEnabled.value)
    }

    @Test
    fun 切换Monet时保持当前浅色深色底色() {
        // 跟随系统 ↔ Monet 跟随系统
        assertEquals(ColorMode.MONET_SYSTEM, monetToggledColorMode(ColorMode.SYSTEM, true))
        assertEquals(ColorMode.SYSTEM, monetToggledColorMode(ColorMode.MONET_SYSTEM, false))
        // 浅色 ↔ Monet 浅色
        assertEquals(ColorMode.MONET_LIGHT, monetToggledColorMode(ColorMode.LIGHT, true))
        assertEquals(ColorMode.LIGHT, monetToggledColorMode(ColorMode.MONET_LIGHT, false))
        // 深色 ↔ Monet 深色
        assertEquals(ColorMode.MONET_DARK, monetToggledColorMode(ColorMode.DARK, true))
        assertEquals(ColorMode.DARK, monetToggledColorMode(ColorMode.MONET_DARK, false))
        // 幂等：已经开着再打开、已经关着再关闭都不变
        assertEquals(ColorMode.MONET_DARK, monetToggledColorMode(ColorMode.MONET_DARK, true))
        assertEquals(ColorMode.LIGHT, monetToggledColorMode(ColorMode.LIGHT, false))
        // 越界值兜底到跟随系统，不崩也不算出负数
        assertEquals(ColorMode.MONET_SYSTEM, monetToggledColorMode(99, true))
        assertEquals(ColorMode.SYSTEM, monetToggledColorMode(-3, false))
    }
}

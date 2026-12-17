package com.nzd.antigravitypanel.data.settings

import com.nzd.antigravitypanel.data.store.KeyValueStore
import com.nzd.antigravitypanel.data.store.StoreKey

/**
 * 首次启动引导的「版权及免责声明」同意状态。
 *
 * 口径照 NexioSchedule 的隐私同意：按**版本号**记录，没有记录或版本太低都要重新走一遍引导；
 * 递增 [CURRENT_VERSION] 就能让全体用户再看一次引导（比如免责声明有实质变更）。
 *
 * 和 `CredentialSession` 一样依赖宿主在 `setContent` 之前预热过存储 ——
 * 首帧就要决定显不显示引导，等不了 suspend 读取，所以用 [KeyValueStore.peek] 同步取。
 */
object OnboardingConsent {

    /** 当前引导（免责声明）版本。内容有实质变更时递增，用户重新经历一次引导。 */
    const val CURRENT_VERSION = 1

    private const val KEY_CONSENT_VERSION = StoreKey.ONBOARDING_CONSENT_VERSION

    /** 是否已同意「当前版本」的声明；无记录或版本过低均为未同意。 */
    fun hasAgreed(store: KeyValueStore): Boolean {
        val saved = store.peek(KEY_CONSENT_VERSION)?.toIntOrNull() ?: return false
        return saved >= CURRENT_VERSION
    }

    /** 记录用户已同意当前版本的声明。引导里的「继续」一按就落盘，中途退出也不会再弹。 */
    suspend fun agree(store: KeyValueStore) {
        store.write(KEY_CONSENT_VERSION, CURRENT_VERSION.toString())
    }

    /** 撤回同意：清空记录，下次启动重新走引导。 */
    suspend fun revoke(store: KeyValueStore) {
        store.remove(KEY_CONSENT_VERSION)
    }
}

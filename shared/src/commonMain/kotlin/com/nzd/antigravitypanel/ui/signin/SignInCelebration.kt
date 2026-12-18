package com.nzd.antigravitypanel.ui.signin

import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

/**
 * 四块签到在 Snackbar 里的项目名。
 *
 * 必须和概览卡片上的标题**一字不差**：用户看到那句提示时，眼睛往往正对着卡片，
 * 两边叫法不同会让他先找一下"说的是哪一块"。
 */
const val MINIPROGRAM_SIGNIN_NAME = "小程序活动中心签到"
const val QQ_GIFT_SIGNIN_NAME = "QQ游戏中心周签到礼包"
const val XINYUE_SIGNIN_NAME = "悦享卡每日礼包"
const val SUPERCORE_SIGNIN_NAME = "超核活动（含组队）"

/**
 * 一块签到**这一轮真的签上了**之后要说的那句话。
 *
 * 只承载"刚刚发生的事"：缓存里的旧结论、本来就已经签过、这一轮只是把状态读回来的，
 * 一律不走这里 —— 否则每天开 app 都会把上周的结论再念一遍，变成噪音。
 *
 * @param item 项目名，取上面那四个常量之一。
 * @param detail 这一轮**真正拿到**的东西，例如「已签到，获得 500 积分」。
 */
data class SignInCelebration(
    val item: String,
    val detail: String,
) {
    /** Snackbar 里的一行。 */
    val text: String get() = "$item：$detail"
}

/**
 * 每块签到各持一份的事件总线。
 *
 * 用 [Channel] 而不是 `MutableSharedFlow`：冷启动时刷新协程可能在 Snackbar 的收集端
 * 订阅之前就跑完，SharedFlow（replay = 0）会把那一句直接丢掉；Channel 会先缓存住，
 * 等 UI 起来再取。容量给足不覆盖，四块一起成功也只是排四条。
 */
internal class SignInCelebrationBus {
    private val channel = Channel<SignInCelebration>(
        capacity = 8,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    val events: Flow<SignInCelebration> = channel.receiveAsFlow()

    fun claim(item: String, detail: String) {
        if (detail.isBlank()) return
        channel.trySend(SignInCelebration(item, detail))
    }
}

package com.nzd.antigravitypanel.ui.navigation

import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.utils.springAnimateToPage

/**
 * 照搬 KernelSU 的 `MainPagerState`：给底栏一份**乐观的、立即生效的选中页**。
 *
 * 为什么不能把 `pagerState.currentPage` 直接喂给底栏：点最左 → 最右时
 * `animateScrollToPage` 会依次扫过中间每一页，`currentPage` 一路变化；而
 * `GlassNavigationBar` 每次拿到新 index 都会重定向前后沿两条独立弹簧（重定向时速度清零），
 * 指示器就会一路抽搐。
 *
 * 这里在 [animateToPage] 被调用的那一刻就把 [selectedPage] 设到目标页并只变这一次，
 * 翻页改用 miuix 的 [springAnimateToPage]（`PagerNavigationSpringSpec`，节奏和指示器的
 * 弹簧一致）；动画期间 [isNavigating] 挡住 [syncPage]，避免中间页的 `currentPage`
 * 把选中态拽回去。手势滑动落在新页后由 [syncPage] 同步回来。
 */
class MainPagerState(
    val pagerState: PagerState,
    private val coroutineScope: CoroutineScope,
) {
    var selectedPage by mutableIntStateOf(pagerState.currentPage)
        private set

    var isNavigating by mutableStateOf(false)
        private set

    private var navJob: Job? = null

    fun animateToPage(targetIndex: Int) {
        if (targetIndex == selectedPage) return

        navJob?.cancel()

        selectedPage = targetIndex
        isNavigating = true

        navJob = coroutineScope.launch {
            val myJob = coroutineContext.job
            try {
                pagerState.springAnimateToPage(targetIndex)
            } finally {
                // 被新的 animateToPage 顶掉时 navJob 已经换人，旧任务不能把标志清掉
                if (navJob == myJob) {
                    isNavigating = false
                    if (pagerState.currentPage != targetIndex) {
                        selectedPage = pagerState.currentPage
                    }
                }
            }
        }
    }

    /** 手势滑动 / 外部滚动落到新页时，把选中态同步回来；导航动画期间不插手。 */
    fun syncPage() {
        if (!isNavigating && selectedPage != pagerState.currentPage) {
            selectedPage = pagerState.currentPage
        }
    }
}

@Composable
fun rememberMainPagerState(
    pagerState: PagerState,
    coroutineScope: CoroutineScope = rememberCoroutineScope(),
): MainPagerState = remember(pagerState, coroutineScope) {
    MainPagerState(pagerState, coroutineScope)
}

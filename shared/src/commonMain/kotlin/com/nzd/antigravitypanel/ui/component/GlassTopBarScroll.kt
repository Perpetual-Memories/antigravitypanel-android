package com.nzd.antigravitypanel.ui.component

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.utils.overScrollVertical

/**
 * GlassTopAppBar 的显隐判据（照 KernelSU `util/TopAppBarScroll.kt` 与 Miuix 示例）。
 *
 * 判据 = 「列表还能往上滚」或「顶部下拉回弹中」。**不要**只依赖
 * `scrollBehavior.state.contentOffset`：实测在部分二级页（Build 计划 / 掉落记录）
 * 上它不随 LazyColumn 滚动更新，顶栏按钮滑动时就不出玻璃底
 * （GlassTopAppBar 提供显式 `isContentScrolled` 重载就是给这种场景用的）。
 */
@Composable
internal fun rememberTopBarOverlap(
    listState: LazyListState,
    scrollBehavior: ScrollBehavior,
): State<Boolean> = remember(listState, scrollBehavior) {
    derivedStateOf {
        listState.canScrollBackward || scrollBehavior.state.overscrollOffset < -1f
    }
}

/**
 * `overScrollVertical` + 把回弹位移写进 `scrollBehavior.state.overscrollOffset`：
 * 短页面（内容不够滚）在顶部下拉回弹时顶栏按钮也能显形。
 */
@Composable
internal fun Modifier.overScrollTopAppBar(scrollBehavior: ScrollBehavior): Modifier {
    val state = scrollBehavior.state
    val onOffsetChanged: (Float) -> Unit = remember(state) { { state.overscrollOffset = it } }
    return overScrollVertical(onOffsetChanged = onOffsetChanged)
}

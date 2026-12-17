package com.nzd.antigravitypanel.ui.wiki

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.nzd.antigravitypanel.ui.component.GlassMenuLayer
import com.nzd.antigravitypanel.ui.component.LocalPageBackdrop
import com.nzd.antigravitypanel.ui.component.copyToClipboard
import com.nzd.antigravitypanel.ui.component.imageVector
import com.nzd.antigravitypanel.ui.component.openUrl
import com.nzd.antigravitypanel.ui.component.rememberGlassMenuState
import com.nzd.antigravitypanel.ui.component.shareText
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.glass.GlassPopupItem
import top.yukonga.miuix.kmp.glass.GlassTransformPopup
import top.yukonga.miuix.kmp.glass.glassPopupAnchor
import top.yukonga.miuix.kmp.glass.glassPopupAnchorContent
import top.yukonga.miuix.kmp.glass.rememberGlassPopupAnchor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** 「更多」菜单里的五项，声明顺序即菜单里的顺序。 */
enum class WikiMoreAction(
    val label: String,
) {
    OPEN_IN_BROWSER("在浏览器中打开"),
    COPY_LINK("复制链接"),
    SHARE_LINK("分享链接"),
    OPEN_GITHUB("访问 GitHub"),
    LOCAL_TEST("本地测试"),
}

/**
 * 「更多」玻璃菜单：触发按钮 + `GlassTransformPopup`（弹层经根宿主渲染）。
 *
 * 动作在**点击时**才去读 `browser` 的当前地址/标题，所以翻页不会把菜单里的回调换掉。
 * 触发按钮保持胶囊里"裸图标"的样子（胶囊自带 Luna 玻璃），只挂 `glassPopupAnchor`；
 * 展开时原按钮隐藏、由弹层画一份 `anchorContent` 作为形变起点。
 */
@Composable
internal fun WikiMoreMenu(
    browser: WikiBrowser,
    onLocalTest: () -> Unit,
) {
    val anchor = rememberGlassPopupAnchor()
    val menu = rememberGlassMenuState()
    val dismiss = remember(menu) { menu::dismiss }
    val backdrop = LocalPageBackdrop.current
    val tint = MiuixTheme.colorScheme.onSurface

    GlassMenuLayer(menu) {
        GlassTransformPopup(
            show = menu.isOpen,
            onDismissRequest = dismiss,
            anchor = anchor,
            backdrop = backdrop,
            anchorContent = { Icon(MiuixIcons.Symbol.More.imageVector, null, tint = tint) },
        ) {
            WikiMoreAction.entries.forEach { action ->
                GlassPopupItem(
                    text = action.label,
                    onClick = {
                        when (action) {
                            WikiMoreAction.OPEN_IN_BROWSER -> openUrl(browser.currentUrl)
                            WikiMoreAction.COPY_LINK ->
                                copyToClipboard(browser.currentUrl, "Wiki 链接")
                            WikiMoreAction.SHARE_LINK ->
                                shareText(browser.currentUrl, browser.currentTitle)
                            WikiMoreAction.OPEN_GITHUB -> openUrl(WIKI_REPO_URL)
                            // 菜单收起与输入框弹出同一帧发生：收起回按钮位置，不叠遮罩
                            WikiMoreAction.LOCAL_TEST -> onLocalTest()
                        }
                        dismiss()
                    },
                )
            }
        }
    }

    IconButton(
        onClick = { if (menu.isOpen) menu.dismiss() else menu.open() },
        modifier = Modifier.glassPopupAnchor(
            anchor = anchor,
            cornerRadius = 21.dp,
            floating = true,
        ),
    ) {
        Icon(
            imageVector = MiuixIcons.Symbol.More.imageVector,
            contentDescription = "更多",
            modifier = Modifier.glassPopupAnchorContent(anchor),
            tint = tint,
        )
    }
}

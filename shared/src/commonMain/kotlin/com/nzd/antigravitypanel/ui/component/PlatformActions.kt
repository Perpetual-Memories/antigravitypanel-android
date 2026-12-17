package com.nzd.antigravitypanel.ui.component

/**
 * 关于页需要的两个平台动作：打开外链、复制文本。
 *
 * 不做成通用工具是刻意的——只有关于页用到，泛化成"平台能力层"只会多一层没人用的抽象。
 */
/**
 * 用系统"打开链接"的方式启动一条 Uri，返回有没有成功拉起。
 *
 * 返回值对**用户自己填的深度链接**（`shortx://…`）很要紧：填错 scheme 时系统那侧
 * 根本没应用能接手，静默失败会让人以为按钮坏了。普通外链没人看返回值，忽略即可。
 */
expect fun openUrl(url: String): Boolean
/** 复制文本到剪贴板。QQ 群号这种东西用户是要去别处粘贴的，只能靠复制。 */
expect fun copyToClipboard(text: String, label: String)

/**
 * 调系统分享面板把一段文本发出去。
 *
 * 只给 wiki 的「分享链接」用，所以签名就一条文本 + 一个可选标题，
 * 不做成通用的文件 / 图文分享。
 *
 * @param title 分享面板上显示的标题，**可以为空**：
 *   不是所有目标应用都吃这个字段，空着也不会崩。
 */
expect fun shareText(text: String, title: String)

/**
 * 弹一条短暂的提示。
 *
 * 用在"已经替你做了某件事，但那件事不值得弹窗"的场合：比如检查更新前把提取码
 * 复制好——复制本身没有 UI 反馈，不说一声用户不知道剪贴板里已经有东西了，
 * 可它又不至于重要到要用户点一下"知道了"。
 */
expect fun showToast(text: String)

/** 当前安装包版本名，用于关于页显示。 */
expect fun appVersionName(): String

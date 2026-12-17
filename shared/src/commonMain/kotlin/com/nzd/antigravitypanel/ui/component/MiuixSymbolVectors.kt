package com.nzd.antigravitypanel.ui.component

import androidx.compose.ui.graphics.vector.ImageVector
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.toImageVector
import java.util.concurrent.ConcurrentHashMap

private val symbolVectors = ConcurrentHashMap<VariableSymbol, ImageVector>()

/**
 * 缓存版的 `VariableSymbol.toImageVector()`。
 *
 * `MiuixIcons.Symbol.X` 返回的是 `VariableSymbol`，每次 `toImageVector()` 都会新建一份
 * ImageVector；顶栏、底栏、列表项里大量图标在每次重组时都会被读到，缓存一份避免反复分配。
 */
internal val VariableSymbol.imageVector: ImageVector
    get() = symbolVectors.computeIfAbsent(this) { it.toImageVector() }

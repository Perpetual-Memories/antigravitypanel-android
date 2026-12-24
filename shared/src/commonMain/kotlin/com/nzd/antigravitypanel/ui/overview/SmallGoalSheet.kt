package com.nzd.antigravitypanel.ui.overview

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nzd.antigravitypanel.data.settings.SmallGoal
import com.nzd.antigravitypanel.data.settings.SmallGoalType
import com.nzd.antigravitypanel.domain.GameMode
import com.nzd.antigravitypanel.domain.mapNameOf
import com.nzd.antigravitypanel.domain.seasonOrderOf
import com.nzd.antigravitypanel.ui.component.LocalPageBackdrop
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassTextField
import top.yukonga.miuix.kmp.preference.WindowDropdownPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 僵尸猎场可选地图：按地图分布页的赛季顺序排（新的在前），名字用官方兜底表。
 * 只列赛季表里的正经猎场图，新手关 / 竞速旧 id 不在里面。
 */
private val HUNT_GOAL_MAPS: List<Pair<Int, String>> =
    seasonOrderOf(GameMode.HUNT)
        .flatMap { it.mapIds }
        .map { it to mapNameOf(it) }

/** 目标数值只收数字，最长 9 位（避免 Int 溢出；也够表达任何现实目标）。 */
private val GoalTargetInputTransformation = InputTransformation {
    val digits = asCharSequence()
    if (digits.length > 9 || !digits.all(Char::isDigit)) revertAllChanges()
}

/**
 * 概览页「小目标」设置弹层。
 *
 * 三个字段：僵尸猎场地名（下拉）、目标类型（总通关局数 / 总积分，下拉）、目标数值（数字输入）。
 * 底部并排两颗按钮：红色「清空」= 删掉已保存的小目标并让卡片退回在线时长；
 * 强调色「保存」= 存下目标并把卡片切到小目标。
 */
@Composable
fun SmallGoalSheet(
    show: Boolean,
    goal: SmallGoal?,
    onSave: (SmallGoal) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    var mapIndex by remember { mutableStateOf(0) }
    var typeIndex by remember { mutableStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    val targetState = rememberTextFieldState()

    LaunchedEffect(show) {
        if (!show) return@LaunchedEffect
        val saved = goal
        mapIndex = HUNT_GOAL_MAPS.indexOfFirst { it.first == saved?.mapId }
            .takeIf { it >= 0 }
            ?: HUNT_GOAL_MAPS.indexOfFirst { it.first == SmallGoal.DEFAULT_MAP_ID }.coerceAtLeast(0)
        typeIndex = saved?.type?.ordinal ?: SmallGoalType.CLEARS.ordinal
        val text = saved?.target?.toString().orEmpty()
        targetState.edit { replace(0, length, text) }
        error = null
    }

    GlassBottomSheet(
        backdrop = LocalPageBackdrop.current,
        show = show,
        title = "小目标",
        // 0.9.5 默认横向 insideMargin 只有 12dp，按钮会贴着大圆角屏幕边缘；
        // 恢复成和账号弹层一致的 24dp，底部再额外多留一段给大圆角。
        insideMargin = DpSize(24.dp, 0.dp),
        onDismissRequest = onDismiss,
    ) { _ ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 两个下拉塞进同一张卡：和设置页的偏好行观感一致，也避免两行散在玻璃上。
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    WindowDropdownPreference(
                        items = HUNT_GOAL_MAPS.map { it.second },
                        selectedIndex = mapIndex.coerceIn(0, (HUNT_GOAL_MAPS.size - 1).coerceAtLeast(0)),
                        title = "地图",
                        modifier = Modifier.fillMaxWidth(),
                        showValue = true,
                        onSelectedIndexChange = { mapIndex = it },
                    )
                    WindowDropdownPreference(
                        items = SmallGoalType.entries.map { it.label },
                        selectedIndex = typeIndex.coerceIn(0, SmallGoalType.entries.lastIndex),
                        title = "目标类型",
                        modifier = Modifier.fillMaxWidth(),
                        showValue = true,
                        onSelectedIndexChange = { typeIndex = it },
                    )
                }
            }

            GlassTextField(
                state = targetState,
                label = "目标数值（${SmallGoalType.entries[typeIndex.coerceIn(0, SmallGoalType.entries.lastIndex)].unit}）",
                modifier = Modifier.fillMaxWidth(),
                lineLimits = TextFieldLineLimits.SingleLine,
                inputTransformation = GoalTargetInputTransformation,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )

            if (error != null) {
                Text(
                    text = error.orEmpty(),
                    fontSize = 13.sp,
                    color = MiuixTheme.colorScheme.error,
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    minHeight = 0.dp,
                    insideMargin = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    colors = ButtonDefaults.buttonColors(
                        color = MiuixTheme.colorScheme.error,
                        contentColor = Color.White,
                    ),
                    onClick = onClear,
                ) {
                    Text("清空", fontSize = 15.sp)
                }
                Button(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    minHeight = 0.dp,
                    insideMargin = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    colors = ButtonDefaults.buttonColors(
                        color = MiuixTheme.colorScheme.primary,
                        contentColor = Color.White,
                    ),
                    onClick = {
                        val target = targetState.text.toString().toIntOrNull()
                        val map = HUNT_GOAL_MAPS.getOrNull(mapIndex)
                        val type = SmallGoalType.entries.getOrNull(typeIndex)
                        if (target == null || target <= 0) {
                            error = "请输入大于 0 的目标数值"
                        } else if (map != null && type != null) {
                            error = null
                            onSave(SmallGoal(mapId = map.first, type = type, target = target))
                        }
                    },
                ) {
                    Text("保存", fontSize = 15.sp)
                }
            }
        }
    }
}

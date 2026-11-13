package com.nyamnyam.feature.meal.ui.mealentry

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.SaveableStateHolder
import androidx.compose.runtime.saveable.rememberSaveableStateHolder

/**
 * 음식 찾기(M5)가 열린 동안 확인 화면(M3 배치)의 화면 상태를 맡아 둔다. 열린 음식 시트, 시트에서 고른 후보와 친 그램, 스크롤이 여기에 든다.
 * 경로는 음식 찾기를 여는 동안 확인 화면을 그리지 않으므로, 맡기지 않으면 확인 화면 안의 `rememberSaveable` 값이 사라진다.
 * [Keep]으로 감싼 확인 화면은 음식 찾기에서 뒤로 돌아오면 떠나기 전 모습으로 다시 그려지고, 화면을 돌려도 맡긴 값이 남는다.
 * 음식 찾기에서 음식을 고르거나 담아 목록이 바뀌면 [reset]으로 맡긴 값을 지워 확인 화면을 새로 그린다.
 * 사용: `val confirmState = rememberMealConfirmStateKeeper()`, `confirmState.Keep { MealConfirmScreen(...) }`, 고른 뒤 `confirmState.reset()`.
 */
internal class MealConfirmStateKeeper(
    private val holder: SaveableStateHolder,
) {
    @Composable
    fun Keep(content: @Composable () -> Unit) = holder.SaveableStateProvider(CONFIRM_STATE_KEY, content)

    fun reset() = holder.removeState(CONFIRM_STATE_KEY)
}

/** 경로마다 하나 둔다. 음식 찾기와 확인 화면을 고르는 분기보다 바깥에서 불러야 음식 찾기가 열린 동안에도 남는다 */
@Composable
internal fun rememberMealConfirmStateKeeper(): MealConfirmStateKeeper {
    val holder = rememberSaveableStateHolder()
    return remember(holder) { MealConfirmStateKeeper(holder) }
}

private const val CONFIRM_STATE_KEY = "meal-confirm"

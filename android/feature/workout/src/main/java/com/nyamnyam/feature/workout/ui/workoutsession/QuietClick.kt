package com.nyamnyam.feature.workout.ui.workoutsession

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis

/** 새로 나타난 단추가 누름을 받기 전에 누름이 없어야 하는 시간 */
internal const val QUIET_CLICK_MILLIS = 500L

/**
 * 하단 같은 자리에 "N세트 완료" → "운동 끝내기" → 끝내기 확인이 차례로 나타나므로, 연타가 앞 단추의 누름을 뒤 단추로 넘겨 운동이 끝나 버린다.
 * 그래서 이 단추는 나타난 뒤 [QUIET_CLICK_MILLIS] 동안 누름이 없어야 [onClick]을 부른다. 그 전의 누름은 버리고 시간을 다시 잰다.
 * 연타가 이어지는 동안에는 부르지 않는다(S15P31E101-700)
 */
@Composable
internal fun rememberQuietClick(onClick: () -> Unit): () -> Unit {
    val latest by rememberUpdatedState(onClick)
    var armed by remember { mutableStateOf(false) }
    var ignored by remember { mutableIntStateOf(0) }
    // 프레임 시계로 잰다. 화면이 그려지는 동안만 흐르고, 테스트 시계로 앞당길 수 있다
    LaunchedEffect(ignored) {
        armed = false
        val start = withFrameMillis { it }
        while (withFrameMillis { it } - start < QUIET_CLICK_MILLIS) Unit
        armed = true
    }
    return remember { { if (armed) latest() else ignored++ } }
}

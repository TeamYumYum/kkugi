package com.nyamnyam.feature.workout.ui.workouthome

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.nyamnyam.feature.workout.data.model.SCHEDULE_ZONE
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

// 진행 중 운동 카드(시안 W1′-2)와 운동 시작 화면의 진행 중 안내(W27)가 함께 쓰는 시각 표시 규칙.
// 시각은 일정과 같은 한국 시간으로 보인다

private val START_CLOCK = DateTimeFormatter.ofPattern("a h:mm", Locale.KOREAN)
private const val MILLIS_PER_MINUTE = 60_000L

/** "오후 7:02". 시작 시각을 한국 시간으로 적는다 */
internal fun Instant.startClockText(): String = START_CLOCK.format(atZone(SCHEDULE_ZONE))

/**
 * "운동 N분째"의 N. 시작한 뒤 지난 분이며, 첫 1분 안에도 0분째가 아니라 1분째로 적는다.
 * 기기 시계가 시작 시각보다 늦어도 1분째다.
 */
internal fun elapsedMinutes(
    startedAt: Instant,
    now: Instant,
): Long = elapsedMinutes(Duration.between(startedAt, now))

/** [elapsedMinutes]와 같은 규칙을 지난 시간에 적용한다. 운동 화면 앱바의 "운동 N분째"·"운동 H시간 M분째"도 이것을 쓴다 */
internal fun elapsedMinutes(elapsed: Duration): Long = elapsed.toMinutes().coerceAtLeast(1)

/**
 * 끝낸 운동 시간의 표시 단위. 분 단위로 내림하며, 1분이 안 되면 "0분" 대신 [UnderMinute]("1분 미만")다.
 * 운동 끝내기 확인(W31) 단추, 완료 화면, 기록 목록과 상세가 함께 따른다. 시계가 거꾸로 간 경우도 [UnderMinute]다
 */
internal sealed interface WorkoutLength {
    data object UnderMinute : WorkoutLength

    data class Minutes(
        val minutes: Int,
    ) : WorkoutLength

    /** @property minutes 시간을 뺀 나머지 분. 0일 수 있다 */
    data class Hours(
        val hours: Int,
        val minutes: Int,
    ) : WorkoutLength
}

internal fun workoutLength(duration: Duration): WorkoutLength {
    val minutes = duration.toMinutes()
    return when {
        minutes < 1 -> WorkoutLength.UnderMinute
        minutes < MINUTES_PER_HOUR -> WorkoutLength.Minutes(minutes.toInt())
        else -> WorkoutLength.Hours((minutes / MINUTES_PER_HOUR).toInt(), (minutes % MINUTES_PER_HOUR).toInt())
    }
}

private const val MINUTES_PER_HOUR = 60L

/**
 * 진행 중 운동의 경과 분을 다시 그릴 현재 시각. [startedAt]이 있고 화면이 RESUMED인 동안만 시작 시각 기준 분마다 갱신한다.
 * 운동에는 일시정지가 없으므로(REQ-WORKOUT-17) 화면이 보이는 동안 숫자가 계속 오른다.
 */
@Composable
internal fun rememberMinuteClock(startedAt: Instant?): Instant {
    var now by remember { mutableStateOf(Instant.now()) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(startedAt, lifecycle) {
        if (startedAt == null) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val current = Instant.now()
                now = current
                val passed = Duration.between(startedAt, current).toMillis().coerceAtLeast(0)
                delay(MILLIS_PER_MINUTE - passed % MILLIS_PER_MINUTE)
            }
        }
    }
    return now
}

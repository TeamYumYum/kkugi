package com.nyamnyam.feature.workout.ui.recordlist

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.nyamnyam.designsystem.component.KkugiBadge
import com.nyamnyam.designsystem.component.KkugiBadgeTone
import com.nyamnyam.feature.workout.R
import com.nyamnyam.feature.workout.data.model.WorkoutSessionState
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

// 기록 목록과 상세가 함께 쓰는 표시 규칙(시안 S15P31E101-117 4장). 시각은 서버 기준과 같은 한국 시간으로 보인다

private val SEOUL: ZoneId = ZoneId.of("Asia/Seoul")
private val DATE_TIME = DateTimeFormatter.ofPattern("M월 d일 (E) HH:mm", Locale.KOREAN)
private val DATE = DateTimeFormatter.ofPattern("M월 d일 (E)", Locale.KOREAN)
private val TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.KOREAN)
private val MONTH_DAY = DateTimeFormatter.ofPattern("M월 d일", Locale.KOREAN)
private val DAY = DateTimeFormatter.ofPattern("d일", Locale.KOREAN)
private val FULL_DATE = DateTimeFormatter.ofPattern("M월 d일 EEEE", Locale.KOREAN)
private val AMPM_TIME = DateTimeFormatter.ofPattern("a h:mm", Locale.KOREAN)
private val CLOCK = DateTimeFormatter.ofPattern("h:mm", Locale.KOREAN)
private const val NOON = 12

internal fun Instant.recordDateTime(): String = DATE_TIME.format(atZone(SEOUL))

private fun Instant.recordTime(): String = TIME.format(atZone(SEOUL))

internal fun LocalDate.recordDate(): String = DATE.format(this)

/** 목록 줄의 날짜. 기록이 속한 날인 종료 시각의 한국 날짜다(계약 `listWorkoutSessions`, 리뷰 F2) */
internal fun Instant.recordListDate(): String = DATE.format(atZone(SEOUL))

/** 상세 수행 줄의 끝 쪽. 시작과 같은 날이면 종료 시각만, 자정을 넘겼으면 종료 날짜까지 쓴다(리뷰 F2) */
internal fun recordPerformedEnd(
    startedAt: Instant,
    endedAt: Instant,
): String =
    if (startedAt.atZone(SEOUL).toLocalDate() == endedAt.atZone(SEOUL).toLocalDate()) {
        endedAt.recordTime()
    } else {
        endedAt.recordDateTime()
    }

/** 보조기술용 "10월 26일" */
internal fun LocalDate.recordMonthDay(): String = MONTH_DAY.format(this)

/** 주 머리의 날짜 범위. 같은 달이면 "10월 19일 ~ 25일", 달이 바뀌면 "10월 26일 ~ 11월 1일"이다(시안 W10) */
internal fun recordWeekRange(
    start: LocalDate,
    end: LocalDate,
): String =
    if (start.month == end.month) {
        "${MONTH_DAY.format(start)} ~ ${DAY.format(end)}"
    } else {
        "${MONTH_DAY.format(start)} ~ ${MONTH_DAY.format(end)}"
    }

/**
 * 기록 상세 머리의 수행 시각(시안 W9). "10월 27일 화요일 · 오후 7:02 – 7:54"이다.
 * 끝 시각은 오전·오후가 같으면 시각만, 다르면 오전·오후를 붙이고, 자정을 넘기면 날짜까지 쓴다(REQ-WORKOUT-28)
 */
internal fun recordDetailPerformed(
    startedAt: Instant,
    endedAt: Instant,
): String {
    val start = startedAt.atZone(SEOUL)
    val end = endedAt.atZone(SEOUL)
    val endText =
        when {
            start.toLocalDate() != end.toLocalDate() -> "${MONTH_DAY.format(end)} ${AMPM_TIME.format(end)}"
            (start.hour < NOON) == (end.hour < NOON) -> CLOCK.format(end)
            else -> AMPM_TIME.format(end)
        }
    return "${FULL_DATE.format(start)} · ${AMPM_TIME.format(start)} – $endText"
}

/** 운동 시간. 1시간 미만 "N분", 이상 "N시간 M분", 0분이면 "N시간" */
@Composable
internal fun recordDuration(
    startedAt: Instant,
    endedAt: Instant,
): String {
    val minutes =
        Duration
            .between(startedAt, endedAt)
            .toMinutes()
            .coerceAtLeast(0)
            .toInt()
    val hours = minutes / MINUTES_PER_HOUR
    val rest = minutes % MINUTES_PER_HOUR
    return when {
        hours == 0 -> stringResource(R.string.record_duration_minutes, rest)
        rest == 0 -> stringResource(R.string.record_duration_hours, hours)
        else -> stringResource(R.string.record_duration_hours_minutes, hours, rest)
    }
}

/** 전송 상태 배지(D42). 색만으로 구분하지 않도록 글자를 함께 둔다 */
@Composable
internal fun RecordStateBadge(state: WorkoutSessionState) {
    val (text, tone) =
        when (state) {
            WorkoutSessionState.UPLOADING -> R.string.record_state_uploading to KkugiBadgeTone.Informative
            WorkoutSessionState.SAVED -> R.string.record_state_saved to KkugiBadgeTone.Positive
            WorkoutSessionState.NEEDS_ATTENTION -> R.string.record_state_needs_attention to KkugiBadgeTone.Warning
            // 진행 중 세션은 기록 목록에 오지 않는다
            WorkoutSessionState.PENDING_UPLOAD, WorkoutSessionState.IN_PROGRESS -> R.string.record_state_pending to KkugiBadgeTone.Neutral
        }
    KkugiBadge(text = stringResource(text), tone = tone)
}

/**
 * 확인 필요의 거절 이유 문구(D43, 플랜 S15P31E101-341 1장 표). 업로드 API가 확인 필요로 만드는 서버 코드만 전용 문구가 있다.
 * 모르는 코드와 null이면 null이고, 화면은 각자의 공통 문구를 쓴다
 */
@StringRes
internal fun rejectReasonRes(code: String?): Int? =
    when (code) {
        "INVALID_INPUT" -> R.string.upload_reject_invalid_input
        "WORKOUT_SESSION_CONTENT_CONFLICT" -> R.string.upload_reject_content_conflict
        "WORKOUT_SESSION_DELETED" -> R.string.upload_reject_deleted
        "WORKOUT_SESSION_CLIENT_UUID_CONFLICT" -> R.string.upload_reject_other_member
        "WORKOUT_SCHEDULE_ALREADY_COMPLETED" -> R.string.upload_reject_schedule_completed
        else -> null
    }

private const val MINUTES_PER_HOUR = 60

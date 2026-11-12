package com.nyamnyam.feature.workout.data.model

import java.time.Clock
import java.time.LocalDate
import java.time.ZoneId

/**
 * 폰에 보관한 서버 일정 하나(REQ-WORKOUT-03, D03·D04·D07). 루틴 이름은 루틴 사본과 [routineId]로 결합한다.
 *
 * @property routineId 루틴이 삭제된 완료 일정이면 null
 * @property completedOnServer 서버에서 완료 세션이 연결됐다. 이 폰의 기록은 [status]가 따로 본다
 * @property completedSessionId 서버가 연결한 완료 세션의 서버 ID. 이 폰에 세션이 없을 때 기록에서 실제로 한 날을 찾는다(REQ-WORKOUT-03)
 */
data class WorkoutSchedule(
    val id: Long,
    val routineId: Long?,
    val scheduledDate: LocalDate,
    val completedOnServer: Boolean,
    val completedSessionId: Long? = null,
)

/** 일정 화면의 상태 넷. 시작할 수 있는 것은 [PLANNED]와 [MISSED](늦은 시작)다 */
enum class ScheduleStatus { PLANNED, MISSED, IN_PROGRESS, COMPLETED }

/**
 * 일정 상태(플랜 S15P31E101-119 결정 6). 완료 > 진행 중 > 미수행 > 예정 순이다.
 * [local]은 이 폰에서 이 일정으로 시작한 세션이다. 일정 하나에 하나뿐이다(D48). 종료했으면 전송 상태와 관계없이 완료다
 */
fun WorkoutSchedule.status(
    local: WorkoutSession?,
    today: LocalDate,
): ScheduleStatus =
    when {
        completedOnServer || (local != null && local.state != WorkoutSessionState.IN_PROGRESS) -> ScheduleStatus.COMPLETED
        local != null -> ScheduleStatus.IN_PROGRESS
        scheduledDate < today -> ScheduleStatus.MISSED
        else -> ScheduleStatus.PLANNED
    }

/** 일정의 예정일·오늘 판단은 서버와 같은 한국 날짜로 한다 */
val SCHEDULE_ZONE: ZoneId = ZoneId.of("Asia/Seoul")

fun Clock.scheduleToday(): LocalDate = instant().atZone(SCHEDULE_ZONE).toLocalDate()

/**
 * 폰이 받아 두는 일정 기간(결정 4). 오늘 28일 전부터 그 날의 365일 뒤까지 양 끝을 포함한다.
 * 서버는 두 날짜의 차이가 366일 이상이면 거절한다(WORKOUT_SCHEDULE_INVALID)
 */
fun scheduleWindow(today: LocalDate): ClosedRange<LocalDate> {
    val from = today.minusDays(SCHEDULE_PAST_DAYS)
    return from..from.plusDays(SCHEDULE_SPAN_DAYS)
}

private const val SCHEDULE_PAST_DAYS = 28L
private const val SCHEDULE_SPAN_DAYS = 365L

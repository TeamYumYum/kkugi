package com.nyamnyam.feature.workout.ui.schedule

import com.nyamnyam.feature.workout.data.model.SCHEDULE_ZONE
import com.nyamnyam.feature.workout.data.model.ScheduleStatus
import com.nyamnyam.feature.workout.data.model.WorkoutRecordPage
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth

// 한 달 일정(W22b)에 끝낸 기록을 더한다. 시안 메모대로 분홍 점은 그날 한 운동이다.
// 예정일에 한 일정 기록은 일정 줄과 점이 이미 "완료"로 보이므로 빼서 두 번 세지 않는다.
// 예정일과 다른 날 한 일정 기록(늦게 시작, REQ-WORKOUT-03)은 실제로 한 날에 기록 줄과 분홍 점으로 보이고,
// 예정일에는 일정 줄만 "완료"로 남기고 점은 두지 않는다

/**
 * 달력에 따로 보이는 기록 한 줄. 일정 없이 한 운동(자유 운동, 루틴에서 바로 시작한 운동)이거나 예정일과 다른 날 한 일정 기록이다.
 * 누르면 기록 상세(W9′)를 연다.
 *
 * @property date 종료 시각의 한국 날짜. 기록 목록과 같은 기준이다(Q-WORKOUT-24)
 * @property routineName 시작 당시 루틴 이름. null이면 자유 운동이다
 * @property scheduledDate 일정에서 시작한 기록이면 그 예정일. 일정 없이 한 운동이거나 모르면 null이다
 */
data class DayRecord(
    val clientId: String,
    val serverId: Long?,
    val routineName: String?,
    val startedAt: Instant,
    val endedAt: Instant,
    val exerciseCount: Int,
    val date: LocalDate,
    val scheduledDate: LocalDate? = null,
)

/** 기록 한 기간의 기록 전부. 예정일은 기록 Repository가 아는 것만 붙는다 */
internal fun WorkoutRecordPage.dayRecords(): List<DayRecord> {
    val scheduled = scheduledDates.mapKeys { it.key.lowercase() }
    return list.items.map {
        DayRecord(
            clientId = it.clientId,
            serverId = it.serverId,
            routineName = it.routineName,
            startedAt = it.startedAt,
            endedAt = it.endedAt,
            exerciseCount = it.exerciseCount,
            date = it.endedAt.atZone(SCHEDULE_ZONE).toLocalDate(),
            scheduledDate = scheduled[it.clientId.lowercase()],
        )
    }
}

/**
 * 달력에 따로 보일 기록: 일정 없이 한 운동과 예정일과 다른 날 한 일정 기록. 예정일에 한 일정 기록은 일정 줄이 맡으므로 뺀다.
 * 기록 Repository가 예정일을 모르면 이 폰의 일정 세션과 서버의 완료 연결로 채운다. 종료 시각 오름차순이다.
 *
 * @param localSchedules 이 폰에서 일정으로 시작한 세션 ID(소문자)와 그 예정일. 예정일이 null이면 어느 날 일정인지 몰라 일정 줄이 맡는다고 보고 뺀다
 * @param serverCompletions 서버가 일정에 연결한 완료 세션의 서버 ID와 그 일정의 예정일
 */
internal fun List<DayRecord>.shownOnCalendar(
    localSchedules: Map<String, LocalDate?>,
    serverCompletions: Map<Long, LocalDate>,
): List<DayRecord> =
    mapNotNull { record ->
        val id = record.clientId.lowercase()
        val scheduled = record.scheduledDate ?: localSchedules[id] ?: record.serverId?.let(serverCompletions::get)
        when {
            scheduled == null && id in localSchedules -> null
            scheduled == record.date -> null
            else -> record.copy(scheduledDate = scheduled)
        }
    }.sortedBy { it.endedAt }

/** 일정 점 뒤에 [month]에 끝낸 기록마다 분홍 점(완료)을 더한다 */
internal fun Map<LocalDate, List<ScheduleStatus>>.withRecordMarks(
    records: List<DayRecord>,
    month: YearMonth,
): Map<LocalDate, List<ScheduleStatus>> {
    val extra = records.filter { YearMonth.from(it.date) == month }.groupBy({ it.date }, { ScheduleStatus.COMPLETED })
    if (extra.isEmpty()) return this
    return (keys + extra.keys).associateWith { date -> this[date].orEmpty() + extra[date].orEmpty() }
}

/**
 * 달력 점이 될 일정 하나.
 *
 * @property performedOn 이 폰 세션으로 아는 실제로 한 날(종료 시각의 한국 날짜). 끝내지 않았거나 이 폰에 세션이 없으면 null
 * @property completedSessionId 서버가 연결한 완료 세션의 서버 ID. 이 폰에 세션이 없으면 기록에서 실제로 한 날을 찾는다
 */
internal data class ScheduleMark(
    val date: LocalDate,
    val status: ScheduleStatus,
    val performedOn: LocalDate?,
    val completedSessionId: Long?,
)

/** 서버가 일정에 연결한 완료 기록. 받은 기간 밖이거나 읽지 못했으면 null이다 */
internal fun List<DayRecord>.completing(sessionId: Long?): DayRecord? = sessionId?.let { id -> firstOrNull { it.serverId == id } }

/**
 * 일정 점. 예정일과 다른 날 한 완료 일정은 예정일에 점을 두지 않는다. 그 운동의 분홍 점은 실제로 한 날의 기록 점이 맡는다.
 * 실제로 한 날을 모르면(서버 완료인데 기록을 받지 못함) 지금처럼 예정일에 완료 점을 둔다
 */
internal fun List<ScheduleMark>.toMarks(records: List<DayRecord>): Map<LocalDate, List<ScheduleStatus>> =
    filterNot { mark ->
        val performed = mark.performedOn ?: records.completing(mark.completedSessionId)?.date
        mark.status == ScheduleStatus.COMPLETED && performed != null && performed != mark.date
    }.groupBy({ it.date }, { it.status })

/** 이 폰에 세션이 없는 서버 완료 일정에 그 기록의 실제로 한 날과 세션을 붙인다. 줄을 누르면 그 기록 상세를 연다 */
internal fun List<ScheduleItem>.withServerRecords(records: List<DayRecord>): List<ScheduleItem> =
    map { item ->
        if (item.sessionClientId != null) return@map item
        val record = records.completing(item.completedSessionId) ?: return@map item
        item.copy(performedOn = record.date, sessionClientId = record.clientId, sessionServerId = record.serverId)
    }

package com.nyamnyam.feature.workout.data.model

import java.time.LocalDate

/**
 * 기록 목록 한 기간과 기록별 예정일(화면 설계 2 W10′a). 예정일이 수행한 날과 다르면 줄에 "일정은 25일(일)"을 적는다.
 *
 * @property scheduledDates 세션 ID별 예정일 사본. 일정에서 시작하지 않은 기록은 없다
 */
data class WorkoutRecordPage(
    val list: WorkoutRecordList,
    val scheduledDates: Map<String, LocalDate> = emptyMap(),
)

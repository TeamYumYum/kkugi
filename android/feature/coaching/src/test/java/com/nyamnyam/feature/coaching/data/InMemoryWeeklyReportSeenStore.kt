package com.nyamnyam.feature.coaching.data

import java.time.LocalDate

/** 테스트용 [WeeklyReportSeenStore]. 회원별 기억을 메모리에 두고 읽기·쓰기 호출을 기록한다 */
class InMemoryWeeklyReportSeenStore : WeeklyReportSeenStore {
    val values = mutableMapOf<Long, LocalDate>()
    val reads = mutableListOf<Long?>()
    val writes = mutableListOf<Pair<Long, LocalDate>>()

    override suspend fun read(memberId: Long?): LocalDate? {
        reads += memberId
        return memberId?.let(values::get)
    }

    override suspend fun remember(
        memberId: Long?,
        weekStartDate: LocalDate,
    ) {
        if (memberId == null) return
        writes += memberId to weekStartDate
        values[memberId] = weekStartDate
    }
}

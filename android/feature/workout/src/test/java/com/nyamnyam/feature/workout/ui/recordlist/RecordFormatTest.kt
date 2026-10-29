package com.nyamnyam.feature.workout.ui.recordlist

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.OffsetDateTime

/** 리뷰 F2. 목록 날짜는 종료 시각의 한국 날짜이고, 상세는 자정을 넘기면 종료 날짜까지 보인다 */
class RecordFormatTest {
    // 한국시간 10월 31일(토) 23:50에 시작해 11월 1일(일) 00:10에 끝낸 운동. 자정과 월 경계를 함께 넘는다
    private val start = OffsetDateTime.parse("2026-10-31T23:50:00+09:00").toInstant()
    private val end = OffsetDateTime.parse("2026-11-01T00:10:00+09:00").toInstant()

    @Test
    fun listDateIsEndDateAcrossMidnightAndMonth() {
        assertEquals("11월 1일 (일)", end.recordListDate())
    }

    @Test
    fun detailShowsEndDateWhenDayChanges() {
        assertEquals("10월 31일 (토) 23:50", start.recordDateTime())
        assertEquals("11월 1일 (일) 00:10", recordPerformedEnd(start, end))
    }

    @Test
    fun detailShowsOnlyEndTimeOnSameDay() {
        val sameDayEnd = OffsetDateTime.parse("2026-10-31T23:58:00+09:00").toInstant()

        assertEquals("23:58", recordPerformedEnd(start, sameDayEnd))
    }
}

package com.nyamnyam.feature.workout.ui.recordlist

import com.nyamnyam.feature.workout.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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

    /** 플랜 S15P31E101-341 T7. 업로드가 확인 필요로 만드는 다섯 코드만 전용 문구이고 나머지는 공통 문구(null)다 */
    @Test
    fun rejectReasonByCode() {
        assertEquals(R.string.upload_reject_invalid_input, rejectReasonRes("INVALID_INPUT"))
        assertEquals(R.string.upload_reject_content_conflict, rejectReasonRes("WORKOUT_SESSION_CONTENT_CONFLICT"))
        assertEquals(R.string.upload_reject_deleted, rejectReasonRes("WORKOUT_SESSION_DELETED"))
        assertEquals(R.string.upload_reject_other_member, rejectReasonRes("WORKOUT_SESSION_CLIENT_UUID_CONFLICT"))
        assertEquals(R.string.upload_reject_schedule_completed, rejectReasonRes("WORKOUT_SCHEDULE_ALREADY_COMPLETED"))
        listOf("UNKNOWN", "NOT_FOUND", null).forEach { assertNull(it, rejectReasonRes(it)) }
    }
}

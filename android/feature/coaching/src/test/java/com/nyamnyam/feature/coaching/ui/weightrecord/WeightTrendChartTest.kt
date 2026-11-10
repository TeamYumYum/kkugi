package com.nyamnyam.feature.coaching.ui.weightrecord

import com.nyamnyam.feature.coaching.data.model.WeightRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.math.BigDecimal
import java.time.LocalDate

/** 플랜 S15P31E101-604 T9. 그래프 좌표와 기간 걸러내기 */
class WeightTrendChartTest {
    private val today = LocalDate.of(2026, 11, 10)

    private fun record(
        daysAgo: Long,
        kg: String,
    ) = WeightRecord(today.minusDays(daysAgo), BigDecimal(kg))

    /** 가로는 날짜 간격 그대로다. 기간 첫날이 0, 오늘이 1이다 */
    @Test
    fun xFollowsDates() {
        val points = chartPoints(listOf(record(29, "63.0"), record(0, "62.0")), start = today.minusDays(29), days = 30)

        assertEquals(0f, points.first().x, 0.0001f)
        assertEquals(1f, points.last().x, 0.0001f)
    }

    /** 작은 흔들림은 세로 폭을 넓혀 평평하게 그린다. 0.2kg 차이가 그래프 높이를 다 쓰지 않는다 */
    @Test
    fun smallChangesStayFlat() {
        val points = chartPoints(listOf(record(1, "62.4"), record(0, "62.6")), start = today.minusDays(29), days = 30)

        assertTrue(points.last().y - points.first().y < 0.15f)
        assertEquals(1f, points.first().y + points.last().y, 0.0001f)
    }

    /** 무거울수록 위에 그린다. 큰 변화에도 점이 그래프 밖으로 나가지 않는다 */
    @Test
    fun heavierIsHigherAndInside() {
        val points = chartPoints(listOf(record(20, "70.0"), record(10, "64.0"), record(0, "60.0")), start = today.minusDays(29), days = 30)

        assertTrue(points[0].y > points[1].y && points[1].y > points[2].y)
        assertTrue(points.all { it.y in 0f..1f })
    }

    /** 누른 자리에서 가로로 가장 가까운 점을 고른다 */
    @Test
    fun nearestByX() {
        val points = listOf(ChartPoint(0f, 0.5f), ChartPoint(0.5f, 0.5f), ChartPoint(1f, 0.5f))

        assertEquals(0, nearestIndex(points, touchX = 0f, width = 320f, padX = 10f))
        assertEquals(1, nearestIndex(points, touchX = 170f, width = 320f, padX = 10f))
        assertEquals(2, nearestIndex(points, touchX = 400f, width = 320f, padX = 10f))
        assertEquals(-1, nearestIndex(emptyList(), touchX = 0f, width = 320f, padX = 10f))
    }

    /** 고른 기간 안의 기록만 날짜 오름차순으로 준다. 기간의 첫날과 오늘을 포함한다 */
    @Test
    fun chartRecordsFilterByPeriod() {
        val records = listOf(record(0, "62.0"), record(29, "63.0"), record(30, "63.5"), record(200, "66.0"))
        val state = WeightRecordUiState(today = today, records = records)

        assertEquals(listOf(record(29, "63.0"), record(0, "62.0")), state.chartRecords)
        assertEquals(3, state.copy(period = WeightPeriod.MONTH_3).chartRecords.size)
        assertEquals(4, state.copy(period = WeightPeriod.YEAR_1).chartRecords.size)
        assertEquals(emptyList<WeightRecord>(), WeightRecordUiState(records = records).chartRecords)
    }

    /** 화면 읽기에는 기간의 처음과 마지막 기록을 알려 준다 */
    @Test
    fun spokenSummary() {
        assertEquals(
            "체중 변화 그래프, 최근 1개월, 기록 2회, 10월 12일 월요일 63.0킬로그램에서 11월 10일 화요일 62.0킬로그램까지",
            WeightRecordTexts.chartSpoken(WeightPeriod.MONTH_1, listOf(record(29, "63.0"), record(0, "62.0"))),
        )
        assertEquals("체중 변화 그래프, 최근 3개월, 기록 없음", WeightRecordTexts.chartSpoken(WeightPeriod.MONTH_3, emptyList()))
        assertEquals("2025년 11월 11일", WeightRecordTexts.dateShort(LocalDate.of(2025, 11, 11), today))
        assertEquals("10월 12일", WeightRecordTexts.dateShort(LocalDate.of(2026, 10, 12), today))
    }
}

package com.nyamnyam.feature.coaching.ui.weeklyreport

import com.nyamnyam.feature.coaching.data.model.DietLevel
import com.nyamnyam.feature.coaching.data.model.WeeklyReportWeight
import com.nyamnyam.feature.coaching.data.model.WeightTrend
import com.nyamnyam.feature.coaching.data.model.WorkoutLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.math.BigDecimal

/** T26. 서버 라벨별 칩 문구, 달성률 버림, 체중 표기(리뷰 X2·X7·X10·X11, 2026-11-03 사용자 결정) */
class WeeklyReportTextsTest {
    @Test
    fun dietAndWorkoutTags() {
        assertEquals("잘 지켰어요", WeeklyReportTexts.dietTag(DietLevel.GOOD))
        assertEquals("절반쯤 지켰어요", WeeklyReportTexts.dietTag(DietLevel.FAIR))
        assertEquals("조금 아쉬워요", WeeklyReportTexts.dietTag(DietLevel.LOW))
        assertNull(WeeklyReportTexts.dietTag(DietLevel.NO_RECORD))
        assertEquals("목표를 채웠어요", WeeklyReportTexts.workoutTag(WorkoutLevel.ACHIEVED))
        assertEquals("아쉽게 놓쳤어요", WeeklyReportTexts.workoutTag(WorkoutLevel.MISSED))
        assertNull(WeeklyReportTexts.workoutTag(WorkoutLevel.NO_GOAL))
    }

    @Test
    fun rate_isFloored() {
        assertEquals("89%", WeeklyReportTexts.rate(BigDecimal("89.9")))
        assertEquals("96%", WeeklyReportTexts.rate(BigDecimal("96.2")))
        assertEquals("100%", WeeklyReportTexts.rate(BigDecimal("100.0")))
        assertEquals(WeeklyReportTexts.NO_RECORD, WeeklyReportTexts.rate(null))
    }

    @Test
    fun weightTexts() {
        val flat = WeeklyReportWeight(BigDecimal("72.40"), BigDecimal("72.50"), BigDecimal("0.10"), WeightTrend.FLAT)
        assertEquals("72.5", WeeklyReportTexts.weightValue(flat))
        assertEquals("72.4kg에서", WeeklyReportTexts.weightCaption(flat))
        assertEquals("거의 그대로예요", WeeklyReportTexts.weightTag(flat))

        val up = WeeklyReportWeight(BigDecimal("70.00"), BigDecimal("70.80"), BigDecimal("0.80"), WeightTrend.UP)
        assertEquals("70.8", WeeklyReportTexts.weightValue(up))
        assertEquals("70.0kg에서", WeeklyReportTexts.weightCaption(up))
        assertEquals("0.8kg 늘었어요", WeeklyReportTexts.weightTag(up))

        // 기록이 하나뿐이면 그 값과 "한 번 기록했어요"만 보이고 칩은 없다
        val single = WeeklyReportWeight(BigDecimal("71.20"), BigDecimal("71.20"), null, WeightTrend.NO_RECORD)
        assertEquals("71.2", WeeklyReportTexts.weightValue(single))
        assertEquals(WeeklyReportTexts.WEIGHT_SINGLE, WeeklyReportTexts.weightCaption(single))
        assertNull(WeeklyReportTexts.weightTag(single))
    }
}

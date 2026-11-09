package com.nyamnyam.feature.coaching.ui.targetcalorie

import com.nyamnyam.feature.coaching.data.FakeTargetCalorieRepository.Companion.BASIS
import com.nyamnyam.feature.coaching.data.model.HoldReason
import com.nyamnyam.feature.coaching.data.model.TargetBasis
import org.junit.Assert.assertEquals
import org.junit.Test

/** 플랜 S15P31E101-500 T9. 숫자에 따라 달라지는 문장과 근거 줄. */
class TargetCalorieTextsTest {
    @Test
    fun weightChangeHasSignAndTwoDecimals() {
        assertEquals("체중 변화 주 -0.14kg", TargetCalorieTexts.weightChange(-0.14))
        assertEquals("체중 변화 주 +0.20kg", TargetCalorieTexts.weightChange(0.2))
        assertEquals("체중 변화 거의 없음", TargetCalorieTexts.weightChange(0.004))
    }

    @Test
    fun rangeAndTomorrowNotice() {
        assertEquals("1,280~1,920 kcal 사이로 정할 수 있어요", TargetCalorieTexts.range(1280..1920))
        assertEquals("1,280~1,920 kcal 사이로 입력해 주세요", TargetCalorieTexts.outOfRange(1280..1920))
        assertEquals("내일부터 1,700 kcal가 적용돼요", TargetCalorieTexts.savedFromTomorrow(1700))
        assertEquals("직접 정한 목표예요. 추천값은 1,600 kcal예요", TargetCalorieTexts.manualNotice(1600))
    }

    @Test
    fun basisLinesFromRecords() {
        assertEquals(
            listOf("지난 2주 평균 섭취 1,950 kcal (12일 기록)", "체중 변화 주 -0.14kg", "하루 추정 소모 2,100 kcal"),
            basisLines(BASIS),
        )
    }

    @Test
    fun holdReasonsComeFirst() {
        assertEquals(
            "기록이 아직 적어서 이번에는 목표를 그대로 두었어요",
            basisLines(BASIS.copy(holdReason = HoldReason.NOT_ENOUGH_RECORDS)).first(),
        )
        assertEquals(
            "체중 기록이 갑자기 크게 바뀌어서 이번에는 목표를 그대로 두었어요",
            basisLines(BASIS.copy(holdReason = HoldReason.IMPLAUSIBLE_RECORDS)).first(),
        )
    }

    @Test
    fun firstTargetHasNoRecordsYet() {
        val first = TargetBasis(null, null, null, null, 2000, null, goalCheckNeeded = true)

        assertEquals(listOf(TargetCalorieTexts.NO_RECORDS_YET, TargetCalorieTexts.GOAL_CHECK), basisLines(first))
        assertEquals(listOf(TargetCalorieTexts.NO_RECORDS_YET), basisLines(null))
    }
}

package com.nyamnyam.feature.coaching.ui.targetcalorie

import com.nyamnyam.feature.coaching.data.FakeTargetCalorieRepository.Companion.BASIS
import com.nyamnyam.feature.coaching.data.model.HoldReason
import com.nyamnyam.feature.coaching.data.model.TargetBasis
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import java.time.LocalDate

/** 플랜 S15P31E101-500 T9. 숫자에 따라 달라지는 문장과 근거 줄. */
class TargetCalorieTextsTest {
    @Test
    fun formulaBasisDoesNotClaimRecordsAreAbsent() {
        // 기록 없음과 2일 기록 뒤 기본 공식 재계산은 같은 근거 형태로 온다.
        val formula = TargetBasis(null, null, null, null, 2000, null, goalCheckNeeded = false)
        assertEquals(
            listOf("기록이 충분히 쌓이면 기록을 바탕으로 목표를 맞춰요."),
            basisLines(formula, 1700),
        )
        assertEquals(basisLines(formula, 1700), basisLines(null, 1700))
        assertEquals(
            "기록이 충분하지 않으면 지금 프로필의 기본 공식으로 계산해요. 오늘 목표부터 바뀌어요.",
            TargetCalorieTexts.RECALC_HINT_NO_RECORDS,
        )
        val insufficient = BASIS.copy(loggedDays = 2, avgIntakeKcal = 2463, holdReason = HoldReason.NOT_ENOUGH_RECORDS)
        assertEquals("지난 2주 평균 섭취 2,463 kcal (2일 기록)", basisLines(insufficient, 1700)[1])
    }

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
        assertEquals("직접 정한 목표예요. 추천 목표는 1,600 kcal예요", TargetCalorieTexts.manualNotice(1600))
        assertEquals("직접 정한 목표예요", TargetCalorieTexts.manualNotice(null))
    }

    /** 626 T1. 추천 목표와 하루 추정 소모의 차이는 두 값의 뺄셈만 쓴다 */
    @Test
    fun gapFromTdee() {
        assertEquals("추정 소모보다 318 kcal 적어요", TargetCalorieTexts.gapFromTdee(1488, 1806))
        assertEquals("추정 소모보다 200 kcal 많아요", TargetCalorieTexts.gapFromTdee(2300, 2100))
        assertEquals("추정 소모보다 1,020 kcal 적어요", TargetCalorieTexts.gapFromTdee(1500, 2520))
        assertEquals("추정 소모와 같아요", TargetCalorieTexts.gapFromTdee(2100, 2100))
    }

    /** 626 T4. 범위의 이유는 추천 목표를 가리킨다. 추천값이 없으면 숫자를 지어내지 않는다 */
    @Test
    fun rangeReason() {
        assertEquals(
            "범위는 추천 목표 1,488 kcal를 기준으로 정해져요.",
            TargetCalorieTexts.rangeReason(1488),
        )
        assertEquals("범위는 추천 목표를 기준으로 정해져요.", TargetCalorieTexts.rangeReason(null))
    }

    /** 626 T5. 매주 목표를 다시 맞추는 일은 화면에서 "자동 조정" 한 가지로만 부른다 */
    @Test
    fun oneTermForWeeklyAdjustment() {
        val texts =
            listOf(
                TargetCalorieTexts.AUTO_TAG,
                TargetCalorieTexts.NO_RECORDS_YET,
                TargetCalorieTexts.RECALC_HINT,
                TargetCalorieTexts.RECALC_HINT_NO_RECORDS,
                TargetCalorieTexts.RECALC_PENDING_BODY,
                TargetCalorieTexts.RECALC_ASKED_ABOVE,
                TargetCalorieTexts.EDIT_HINT,
                TargetCalorieTexts.BASIS_NOTE,
                TargetCalorieTexts.GOAL_CHECK,
                TargetCalorieTexts.RECALC_OVERRIDES_MANUAL,
                TargetCalorieTexts.nextAdjustment(LocalDate.of(2026, 11, 10)),
                TargetCalorieTexts.manualNotice(1600),
                TargetCalorieTexts.manualNotice(null),
                TargetCalorieTexts.rangeReason(1600),
                TargetCalorieTexts.rangeReason(null),
                TargetCalorieTexts.range(1280..1920),
                TargetCalorieTexts.outOfRange(1280..1920),
                TargetCalorieTexts.savedFromTomorrow(1700),
                TargetCalorieTexts.recommended(1600, 2100),
            ) + HoldReason.entries.map(TargetCalorieTexts::holdReason)

        texts.forEach { assertFalse(it, it.contains("재조정")) }
        // 추천 목표도 한 가지 이름으로만 부른다
        texts.forEach { assertFalse(it, it.contains("추천값")) }
        // S15P31E101-702. "자동 조정"은 목표 카드의 다음 조정일 한 곳에만 쓴다
        val withTerm = texts.filter { it.contains("자동 조정") }
        assertEquals(listOf(TargetCalorieTexts.nextAdjustment(LocalDate.of(2026, 11, 10))), withTerm)
    }

    @Test
    fun basisLinesFromRecords() {
        assertEquals(
            listOf("지난 2주 평균 섭취 1,950 kcal (12일 기록)", "체중 변화 주 -0.14kg", "하루 추정 소모 2,100 kcal"),
            basisLines(BASIS, null),
        )
        // 626 T2. 추천 목표가 있으면 추정 소모와의 차이를 마지막 줄로 읽는다
        assertEquals(
            "추천 목표 1,600 kcal, 추정 소모보다 500 kcal 적어요",
            basisLines(BASIS, 1600).last(),
        )
    }

    @Test
    fun holdReasonsComeFirst() {
        assertEquals(
            "기록이 아직 적어서 이번에는 목표를 그대로 두었어요",
            basisLines(BASIS.copy(holdReason = HoldReason.NOT_ENOUGH_RECORDS), 1600).first(),
        )
        assertEquals(
            "체중 기록이 갑자기 크게 바뀌어서 이번에는 목표를 그대로 두었어요",
            basisLines(BASIS.copy(holdReason = HoldReason.IMPLAUSIBLE_RECORDS), 1600).first(),
        )
    }

    @Test
    fun firstTargetHasNoRecordsYet() {
        val first = TargetBasis(null, null, null, null, 2000, null, goalCheckNeeded = true)

        // 기록 근거가 없으면 추천 목표가 있어도 차이 줄을 만들지 않는다. 공식으로 낸 추정 소모를 보이지 않기 때문이다
        assertEquals(listOf(TargetCalorieTexts.NO_RECORDS_YET, TargetCalorieTexts.GOAL_CHECK), basisLines(first, 1700))
        assertEquals(listOf(TargetCalorieTexts.NO_RECORDS_YET), basisLines(null, 1700))
    }

    /** 604 T1. 주간 재조정은 월요일에 돈다. 월요일 당일에는 이미 돌았으므로 다음 주 월요일이다 */
    @Test
    fun nextAdjustment() {
        assertEquals("다음 자동 조정은 11월 16일 (월)이에요", TargetCalorieTexts.nextAdjustment(LocalDate.of(2026, 11, 10)))
        assertEquals("다음 자동 조정은 11월 23일 (월)이에요", TargetCalorieTexts.nextAdjustment(LocalDate.of(2026, 11, 16)))
        assertEquals("다음 자동 조정은 12월 7일 (월)이에요", TargetCalorieTexts.nextAdjustment(LocalDate.of(2026, 11, 30)))
    }

    /** 604 T2. 근거 표는 값이 있는 줄만 만든다. 기록 근거가 없으면 공식으로 낸 추정 소모도 보이지 않는다 */
    @Test
    fun basisRowsFromRecords() {
        assertEquals(
            listOf(
                BasisRow("지난 2주 평균 섭취", "1,950 kcal", "12일 기록"),
                BasisRow("체중 변화", "주 -0.14kg"),
                BasisRow("하루 추정 소모", "2,100 kcal"),
            ),
            basisRows(BASIS, null),
        )
        assertEquals(
            listOf(BasisRow("지난 2주 평균 섭취", "1,950 kcal"), BasisRow("하루 추정 소모", "2,100 kcal")),
            basisRows(BASIS.copy(loggedDays = null, weightKgPerWeek = null), null),
        )
        assertEquals(emptyList<BasisRow>(), basisRows(TargetBasis(null, null, null, null, 2000, null, goalCheckNeeded = false), 1700))
        assertEquals(emptyList<BasisRow>(), basisRows(null, 1700))
        assertEquals("거의 없음", TargetCalorieTexts.weightPerWeek(0.004))
        assertEquals("주 +0.20kg", TargetCalorieTexts.weightPerWeek(0.2))
    }

    /** 626 T2. 추천 목표 줄은 추천값과 추정 소모가 둘 다 있을 때만 생기고, 값 아래에 추정 소모와의 차이를 쓴다 */
    @Test
    fun basisRowsShowRecommendedGap() {
        assertEquals(
            BasisRow("추천 목표", "1,600 kcal", "추정 소모보다 500 kcal 적어요"),
            basisRows(BASIS, 1600).last(),
        )
        assertEquals(4, basisRows(BASIS, 1600).size)
        // 추정 소모가 없으면 차이를 낼 수 없으므로 추천 목표 줄도 만들지 않는다
        assertEquals(
            listOf(BasisRow("지난 2주 평균 섭취", "1,950 kcal", "12일 기록"), BasisRow("체중 변화", "주 -0.14kg")),
            basisRows(BASIS.copy(estimatedTdeeKcal = null), 1600),
        )
        assertEquals(
            listOf("지난 2주 평균 섭취 1,950 kcal (12일 기록)", "체중 변화 주 -0.14kg"),
            basisLines(BASIS.copy(estimatedTdeeKcal = null), 1600),
        )
        // 표와 화면 읽기 요약은 같은 줄을 같은 순서로 담는다
        assertEquals(basisRows(BASIS, 1600).size, basisLines(BASIS, 1600).size)
        assertEquals(basisRows(BASIS, null).size, basisLines(BASIS, null).size)
    }
}

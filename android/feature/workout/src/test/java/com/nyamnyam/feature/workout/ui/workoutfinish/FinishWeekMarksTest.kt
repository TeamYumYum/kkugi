package com.nyamnyam.feature.workout.ui.workoutfinish

import com.nyamnyam.feature.workout.data.model.GoalHistoryWeek
import com.nyamnyam.feature.workout.data.model.WeeklyGoalHistory
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** 플랜 S15P31E101-644 T10. 판정 이력의 마지막 5주를 시안 W8의 주 표시로 바꾼다 */
class FinishWeekMarksTest {
    /** 6주 이력에서 마지막 5주만 쓰고, `to`가 든 주가 이번 주다. 달성은 체크, 미달성과 판정 없음은 서로 다른 상태다(리뷰 R2 F6) */
    @Test
    fun lastFiveWeeksEndWithCurrent() {
        val history =
            WeeklyGoalHistory(
                to = LocalDate.parse("2026-10-28"),
                weeks =
                    listOf(
                        week("2026-09-21", true),
                        week("2026-09-28", false),
                        week("2026-10-05", true),
                        week("2026-10-12", null),
                        week("2026-10-19", true),
                        week("2026-10-26", null),
                    ),
            )

        val marks = history.toFinishWeeks()

        assertEquals(
            listOf(
                FinishWeek(LocalDate.parse("2026-09-28"), FinishWeekState.MISSED),
                FinishWeek(LocalDate.parse("2026-10-05"), FinishWeekState.DONE),
                FinishWeek(LocalDate.parse("2026-10-12"), FinishWeekState.NONE),
                FinishWeek(LocalDate.parse("2026-10-19"), FinishWeekState.DONE),
                FinishWeek(LocalDate.parse("2026-10-26"), FinishWeekState.CURRENT),
            ),
            marks,
        )
    }

    /** 이력에 없는 주도 판정 없음으로 자리를 채워 늘 5개다. 이번 주가 달성이어도 이번 주 표시는 불꽃이다 */
    @Test
    fun missingWeeksAreFilledAsMissed() {
        val history = WeeklyGoalHistory(LocalDate.parse("2026-11-01"), listOf(week("2026-10-26", true)))

        val marks = history.toFinishWeeks()

        assertEquals(5, marks.size)
        assertEquals(LocalDate.parse("2026-09-28"), marks.first().weekStartDate)
        assertEquals(List(4) { FinishWeekState.NONE } + FinishWeekState.CURRENT, marks.map { it.state })
    }

    private fun week(
        start: String,
        achieved: Boolean?,
    ) = GoalHistoryWeek(LocalDate.parse(start), achieved, targetCount = achieved?.let { 3 })
}

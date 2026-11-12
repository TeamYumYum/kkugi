package com.nyamnyam.feature.workout.data

import com.nyamnyam.feature.workout.data.model.GoalProgress
import com.nyamnyam.feature.workout.data.model.GoalWeek
import com.nyamnyam.feature.workout.data.model.WeeklyGoal
import com.nyamnyam.feature.workout.data.model.WeeklyGoalHistory
import com.nyamnyam.feature.workout.data.model.WorkoutStreak
import java.time.LocalDate

/** ViewModel 테스트용 주간 목표·스트릭 Repository 대역. 응답은 함수로 바꾸고 부른 횟수를 센다 */
class FakeWeeklyWorkoutRepository(
    var goal: suspend () -> WeeklyGoal = { UNSET },
    var put: suspend (Int) -> WeeklyGoal = { configured(it, it) },
    var streak: suspend () -> WorkoutStreak = { WorkoutStreak(0, null) },
    var last: WeeklyGoal? = null,
    var lastStreakValue: WorkoutStreak? = null,
    var history: suspend () -> WeeklyGoalHistory = { WeeklyGoalHistory(THIS_MONDAY.plusDays(2), emptyList()) },
) : WeeklyWorkoutRepository {
    var getHistoryCount = 0
    var getGoalCount = 0
    var getStreakCount = 0
    val putCounts = mutableListOf<Int>()

    override suspend fun getGoal(): WeeklyGoal {
        getGoalCount++
        return goal()
    }

    override suspend fun setGoal(targetCount: Int): WeeklyGoal {
        putCounts += targetCount
        return put(targetCount)
    }

    override suspend fun getStreak(): WorkoutStreak {
        getStreakCount++
        return streak()
    }

    override suspend fun getHistory(): WeeklyGoalHistory {
        getHistoryCount++
        return history()
    }

    override suspend fun lastGoal(): WeeklyGoal? = last

    override suspend fun lastStreak(): WorkoutStreak? = lastStreakValue

    companion object {
        val THIS_MONDAY: LocalDate = LocalDate.parse("2026-10-26")
        val NEXT_MONDAY: LocalDate = THIS_MONDAY.plusWeeks(1)
        val UNSET = WeeklyGoal(configured = false, thisWeek = null, nextWeek = null, progress = null)

        fun configured(
            thisWeek: Int,
            nextWeek: Int,
            counted: Int? = 0,
            achieved: Boolean = false,
            firstWeek: Boolean = false,
        ) = WeeklyGoal(
            configured = true,
            thisWeek = GoalWeek(THIS_MONDAY, thisWeek, firstWeek),
            nextWeek = GoalWeek(NEXT_MONDAY, nextWeek, firstWeek = false),
            progress = counted?.let { GoalProgress(it, achieved) },
        )
    }
}

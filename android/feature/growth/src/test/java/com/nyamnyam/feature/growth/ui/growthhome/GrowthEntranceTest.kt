package com.nyamnyam.feature.growth.ui.growthhome

import com.nyamnyam.feature.growth.data.model.EntranceMemory
import com.nyamnyam.feature.growth.data.model.GrowthSamples
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/**
 * 플랜 S15P31E101-253 T14~T19. 성장 탭에 들어올 때의 연출을 정하는 규칙(설계 결정 15·16).
 * 진행 중 목데이터는 오늘이 10/21(수)이고 블럭 길이 10/13~10/21(위치 0~8)이다.
 */
class GrowthEntranceTest {
    private val ongoing = GrowthSamples.ongoing.toContent()

    private fun d(day: Int): LocalDate = LocalDate.of(2026, 10, day)

    private fun seenOn(date: LocalDate?) = EntranceMemory(lastSeenOn = date, celebratedWeek = null)

    /** 식단 스트릭 일수와 최고 기록만 바꾼 진행 중 목데이터 */
    private fun diet(
        days: Int,
        longest: Int,
    ) = GrowthSamples.ongoing
        .copy(dietStreak = GrowthSamples.ongoing.dietStreak.copy(days = days, longestDays = longest))
        .toContent()

    /** 기기에 기억해 둔 "마지막으로 본 식단 값". null이면 아직 본 적이 없다 */
    private fun seenDiet(
        days: Int?,
        longest: Int?,
    ) = EntranceMemory(lastSeenOn = null, celebratedWeek = null, lastSeenDietDays = days, lastSeenDietLongestDays = longest)

    @Test
    fun firstVisitDoesNotWalk() {
        assertNull(entranceOf(ongoing, seenOn(null)).walkFrom)
    }

    @Test
    fun newDayWalksOneStep() {
        // 어제 본 회원은 어제 블럭(끝에서 두 번째)에서 오늘 블럭으로 한 칸 걷는다
        assertEquals(ongoing.path.lastIndex - 1, entranceOf(ongoing, seenOn(d(20))).walkFrom)
    }

    @Test
    fun sameDayDoesNotWalk() {
        assertNull(entranceOf(ongoing, seenOn(d(21))).walkFrom)
    }

    @Test
    fun twoDaysAwayWalksTwoSteps() {
        assertEquals(ongoing.path.lastIndex - 2, entranceOf(ongoing, seenOn(d(19))).walkFrom)
    }

    @Test
    fun longAbsenceWalksFromYesterday() {
        // 사흘 넘게 비웠으면 어제 블럭에서 한 칸만 걷는다(R2)
        assertEquals(ongoing.path.lastIndex - 1, entranceOf(ongoing, seenOn(d(14))).walkFrom)
    }

    // 플랜 S15P31E101-260 T6. 이어 오던 스트릭이 끊긴 날에는 위로 소식을 띄우고, 이어 온 일수를 그대로 알려 준다(설계 결정 4)
    @Test
    fun showsComfortNewsWhenStreakBroke() {
        assertEquals(GrowthNews.DietStreakBroken(previousDays = 9), entranceOf(diet(days = 0, longest = 12), seenDiet(9, 12)).news)
    }

    // 플랜 S15P31E101-260 T7. 처음 보는 회원에게는 띄우지 않는다. 지난번과 견줄 값이 없어 알릴 일이 생겼는지 알 수 없다
    @Test
    fun noComfortNewsOnFirstVisit() {
        assertNull(entranceOf(diet(days = 0, longest = 0), seenDiet(null, null)).news)
    }

    // 플랜 S15P31E101-260 T8. 최고 기록이 지난번에 본 값보다 커지면 축하 소식을 띄운다
    @Test
    fun showsRecordNewsWhenLongestGrew() {
        assertEquals(GrowthNews.DietNewRecord, entranceOf(diet(days = 13, longest = 13), seenDiet(12, 12)).news)
    }

    // 플랜 S15P31E101-260 T9. 최고 기록이 그대로면 띄우지 않는다. 같은 소식을 날마다 다시 보여 주지 않기 위해서다
    @Test
    fun noRecordNewsWhenLongestUnchanged() {
        assertNull(entranceOf(diet(days = 13, longest = 13), seenDiet(13, 13)).news)
    }

    // 플랜 S15P31E101-260 T10. 지금 스트릭이 최고 기록보다 짧으면 이번에 기록을 쓴 것이 아니다
    @Test
    fun noRecordNewsWhenCurrentShorterThanLongest() {
        assertNull(entranceOf(diet(days = 5, longest = 13), seenDiet(5, 10)).news)
    }

    @Test
    fun celebratesOncePerWeek() {
        val achieved = GrowthSamples.workoutAchievedThisWeek.toContent()
        val monday = d(19)

        assertTrue(entranceOf(achieved, EntranceMemory(lastSeenOn = null, celebratedWeek = null)).celebrate)
        assertTrue(entranceOf(achieved, EntranceMemory(lastSeenOn = null, celebratedWeek = d(12))).celebrate)
        assertFalse(entranceOf(achieved, EntranceMemory(lastSeenOn = null, celebratedWeek = monday)).celebrate)
        assertFalse(entranceOf(ongoing, EntranceMemory(lastSeenOn = null, celebratedWeek = null)).celebrate)
    }

    private fun seenWorkout(
        weeks: Int?,
        longest: Int?,
    ) = EntranceMemory(
        lastSeenOn = null,
        celebratedWeek = null,
        lastSeenWorkoutWeeks = weeks,
        lastSeenWorkoutLongestWeeks = longest,
    )

    @Test
    fun workoutStreakBrokenShowsConsolation() {
        val content = ongoing.copy(workoutStreakWeeks = 0)
        assertEquals(GrowthNews.WorkoutStreakBroken(3), entranceOf(content, seenWorkout(3, 3)).news)
    }

    @Test
    fun workoutNewRecordShowsCelebration() {
        val content = ongoing.copy(workoutStreakWeeks = 4, workoutLongestWeeks = 4)
        assertEquals(GrowthNews.WorkoutNewRecord, entranceOf(content, seenWorkout(3, 3)).news)
    }

    @Test
    fun workoutNewsWinsOverDietNews() {
        val broken = diet(0, 9).copy(workoutStreakWeeks = 0)
        val memory = seenWorkout(3, 3).copy(lastSeenDietDays = 9, lastSeenDietLongestDays = 9)
        assertEquals(GrowthNews.WorkoutStreakBroken(3), entranceOf(broken, memory).news)
        val records = diet(10, 10).copy(workoutStreakWeeks = 4, workoutLongestWeeks = 4)
        assertEquals(GrowthNews.WorkoutNewRecord, entranceOf(records, memory).news)
    }

    @Test
    fun celebrationWinsOverConsolation() {
        val memory = seenWorkout(3, 3).copy(lastSeenDietDays = 9, lastSeenDietLongestDays = 9)
        val workoutRecord = diet(0, 9).copy(workoutStreakWeeks = 4, workoutLongestWeeks = 4)
        assertEquals(GrowthNews.WorkoutNewRecord, entranceOf(workoutRecord, memory).news)
        val dietRecord = diet(10, 10).copy(workoutStreakWeeks = 0)
        assertEquals(GrowthNews.DietNewRecord, entranceOf(dietRecord, memory).news)
    }

    @Test
    fun firstVisitShowsNoWorkoutNews() {
        assertNull(entranceOf(ongoing.copy(workoutStreakWeeks = 0), seenWorkout(null, null)).news)
        assertNull(entranceOf(ongoing.copy(workoutStreakWeeks = 4, workoutLongestWeeks = 4), seenWorkout(null, null)).news)
    }

    @Test
    fun neverWorkedOutShowsNoNews() {
        assertNull(entranceOf(ongoing.copy(workoutStreakWeeks = 0), seenWorkout(0, 0)).news)
    }

    @Test
    fun workoutRecordMustBeNewAndCurrent() {
        val content = ongoing.copy(workoutStreakWeeks = 4, workoutLongestWeeks = 4)
        assertNull(entranceOf(content, seenWorkout(4, 4)).news)
        assertNull(entranceOf(content.copy(workoutStreakWeeks = 2), seenWorkout(2, 3)).news)
    }

    @Test
    fun workoutRecordCoexistsWithWeeklyCelebration() {
        val content = GrowthSamples.workoutAchievedThisWeek.toContent().copy(workoutStreakWeeks = 4, workoutLongestWeeks = 4)
        val entrance = entranceOf(content, seenWorkout(3, 3))
        assertTrue(entrance.celebrate)
        assertEquals(GrowthNews.WorkoutNewRecord, entrance.news)
    }
}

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

    @Test
    fun celebratesOncePerWeek() {
        val achieved = GrowthSamples.workoutAchievedThisWeek.toContent()
        val monday = d(19)

        assertTrue(entranceOf(achieved, EntranceMemory(lastSeenOn = null, celebratedWeek = null)).celebrate)
        assertTrue(entranceOf(achieved, EntranceMemory(lastSeenOn = null, celebratedWeek = d(12))).celebrate)
        assertFalse(entranceOf(achieved, EntranceMemory(lastSeenOn = null, celebratedWeek = monday)).celebrate)
        assertFalse(entranceOf(ongoing, EntranceMemory(lastSeenOn = null, celebratedWeek = null)).celebrate)
    }
}

package com.nyamnyam.feature.workout.ui.workoutsession

import com.nyamnyam.feature.workout.ui.workoutfinish.checkedAtText
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.util.TimeZone

/** S15P31E101-721. 기기 시간대가 한국이 아니어도 운동 시각은 운동 탭과 같은 서버 기준(Asia/Seoul)으로 보인다 */
class WorkoutTimeZoneTest {
    private lateinit var original: TimeZone

    @Before
    fun setUp() {
        original = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
    }

    @After
    fun tearDown() {
        TimeZone.setDefault(original)
    }

    @Test
    fun timeText_usesSeoulEvenWhenDeviceIsUtc() {
        assertEquals("오전 11:24", timeText(Instant.parse("2026-11-16T02:24:00Z")))
    }

    @Test
    fun checkedAtText_usesSeoulEvenWhenDeviceIsUtc() {
        // UTC로는 11월 15일 23:30이지만 서울로는 11월 16일 오전 8:30이다
        val checkedAt = Instant.parse("2026-11-15T23:30:00Z")

        assertEquals("11월 16일 오전 8:30", checkedAtText(checkedAt, today = java.time.LocalDate.of(2026, 11, 17)))
    }
}

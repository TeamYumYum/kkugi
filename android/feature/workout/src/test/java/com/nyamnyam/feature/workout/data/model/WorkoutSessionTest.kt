package com.nyamnyam.feature.workout.data.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** 플랜 S15P31E101-112 T11: 복귀 때 지난 휴식은 끝난 상태다(REQ-WORKOUT-20) */
class WorkoutSessionTest {
    private val rest = SessionRest(endsAt = Instant.parse("2026-10-26T01:00:00Z"), exerciseOrder = 1, setNo = 1)

    @Test
    fun restEndedAfterRestart() {
        assertTrue(rest.isOver(Instant.parse("2026-10-26T01:00:01Z")))
        assertTrue(rest.isOver(Instant.parse("2026-10-26T01:00:00Z")))
        assertFalse(rest.isOver(Instant.parse("2026-10-26T00:59:59Z")))
    }
}

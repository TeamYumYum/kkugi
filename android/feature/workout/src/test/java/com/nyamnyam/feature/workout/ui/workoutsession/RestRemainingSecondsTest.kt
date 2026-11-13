package com.nyamnyam.feature.workout.ui.workoutsession

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

/** 플랜 S15P31E101-676 T7. 휴식 남은 초는 휴식 길이보다 길게 보이지 않고, 끝난 뒤엔 0이다 */
class RestRemainingSecondsTest {
    private val completedAt = Instant.parse("2026-11-13T10:00:00Z")
    private val endsAt = completedAt.plusSeconds(120)

    @Test
    fun clampsToRestLengthRightAfterCompletion() {
        // 화면 시각은 초 단위로만 바뀌어 완료보다 0.4초 이르다
        assertEquals(120, restRemainingSeconds(completedAt.minusMillis(400), completedAt, endsAt))
        assertEquals(120, restRemainingSeconds(completedAt.plusMillis(500), completedAt, endsAt))
        assertEquals(119, restRemainingSeconds(completedAt.plusSeconds(1), completedAt, endsAt))
    }

    @Test
    fun zeroAfterEnd() {
        assertEquals(0, restRemainingSeconds(endsAt, completedAt, endsAt))
        assertEquals(0, restRemainingSeconds(endsAt.plusSeconds(5), completedAt, endsAt))
    }
}

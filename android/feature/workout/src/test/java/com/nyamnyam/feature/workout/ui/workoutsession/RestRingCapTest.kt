package com.nyamnyam.feature.workout.ui.workoutsession

import androidx.compose.ui.graphics.StrokeCap
import org.junit.Assert.assertEquals
import org.junit.Test

/** 플랜 S15P31E101-663 T5. 휴식 고리(W6′-1)는 남은 빈틈이 굵기보다 좁을 때만 평평한 끝으로 그려 12시 자리의 겹침을 막는다 */
class RestRingCapTest {
    @Test
    fun almostFullRing_usesButtCap() {
        // 반지름 100, 굵기 14: 빈틈 4도는 약 7로 굵기보다 좁다
        assertEquals(StrokeCap.Butt, restRingCap(356f, 14f, 100f))
        assertEquals(StrokeCap.Butt, restRingCap(360f, 14f, 100f))
    }

    @Test
    fun partialRing_keepsRoundCap() {
        assertEquals(StrokeCap.Round, restRingCap(270f, 14f, 100f))
        assertEquals(StrokeCap.Round, restRingCap(0f, 14f, 100f))
    }
}

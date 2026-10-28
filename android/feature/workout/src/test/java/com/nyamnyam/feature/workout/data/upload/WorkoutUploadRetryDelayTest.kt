package com.nyamnyam.feature.workout.data.upload

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.random.Random

/** 플랜 S15P31E101-100 T15. API 규약 7장 백그라운드 전송: 기준 30초, 상한 30분, full jitter */
class WorkoutUploadRetryDelayTest {
    /** 상한(미포함) 바로 아래를 고르는 난수 */
    private val highest =
        object : Random() {
            override fun nextBits(bitCount: Int): Int = error("쓰지 않는다")

            override fun nextLong(until: Long): Long = until - 1
        }

    private val lowest =
        object : Random() {
            override fun nextBits(bitCount: Int): Int = error("쓰지 않는다")

            override fun nextLong(until: Long): Long = 0
        }

    @Test
    fun fullJitterWithinCap() {
        val ceilings =
            mapOf(
                1 to 30_000L,
                2 to 60_000L,
                3 to 120_000L,
                6 to 960_000L,
                7 to 1_800_000L,
                100 to 1_800_000L,
                Int.MAX_VALUE to 1_800_000L,
            )
        for ((failures, ceiling) in ceilings) {
            assertEquals("$failures", ceiling - 1, uploadRetryDelayMillis(failures, highest))
            assertEquals("$failures", 0L, uploadRetryDelayMillis(failures, lowest))
        }
    }
}

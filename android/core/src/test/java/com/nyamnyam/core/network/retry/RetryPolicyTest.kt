package com.nyamnyam.core.network.retry

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** 재시도 정책의 대기 시간과 최대 횟수(S15P31E101-238). */
class RetryPolicyTest {
    private val random = Random(42)

    @Test
    fun noRetryNeverRetries() {
        assertNull(RetryPolicy.NoRetry.delayAfter(1, random))
    }

    @Test
    fun fixedWaitsSameIntervalUntilMaxAttempts() {
        val policy = RetryPolicy.Fixed(interval = 2.0, maxAttempts = 3)

        assertEquals(2.0, policy.delayAfter(1, random)!!, 0.0)
        assertEquals(2.0, policy.delayAfter(2, random)!!, 0.0)
        assertNull(policy.delayAfter(3, random))
    }

    @Test
    fun exponentialDoublesAndStopsAtCap() {
        val policy = RetryPolicy.Exponential(base = 1.0, cap = 5.0, maxAttempts = 6)

        val delays = (1..5).map { policy.delayAfter(it, random)!! }

        assertEquals(listOf(1.0, 2.0, 4.0, 5.0, 5.0), delays)
        assertNull(policy.delayAfter(6, random))
    }

    @Test
    fun fullJitterStaysBetweenZeroAndExponentialCeiling() {
        val policy = RetryPolicy.FullJitter(base = 1.0, cap = 8.0, maxAttempts = 10)

        for (attempt in 1..9) {
            repeat(1_000) {
                val delay = policy.delayAfter(attempt, random)!!
                assertTrue("attempt=$attempt delay=$delay", delay >= 0.0 && delay < ceiling(1.0, 8.0, attempt))
            }
        }
        assertNull(policy.delayAfter(10, random))
    }

    @Test
    fun fullJitterSpreadsDelaysOfSameAttempt() {
        val policy = RetryPolicy.FullJitter(base = 1.0, cap = 30.0, maxAttempts = 6)

        // 같은 순간에 4번째 시도까지 실패한 클라이언트 1,000개가 다시 보내는 시각이 상한 8초 안에서 고르게 흩어지는지 본다
        val delays = List(1_000) { policy.delayAfter(4, random)!! }
        val perSecond = delays.groupingBy { it.toInt() }.eachCount()

        assertEquals(8, perSecond.size)
        assertTrue(perSecond.toString(), perSecond.values.all { it in 75..175 })
    }
}

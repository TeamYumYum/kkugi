package com.nyamnyam.core.network.retry

import kotlin.math.min
import kotlin.math.pow
import kotlin.random.Random

/**
 * 실패한 시도 뒤에 얼마나 기다렸다가 다시 보낼지 정하는 재시도 정책(S15P31E101-238). 시간 단위는 논리 초다.
 *
 * 생산 코드에는 아직 재시도가 없다. 이 정책들은 비교 실험용이며, 결과를 보고 API 규약 7장과 구현을 따로 정한다.
 */
sealed interface RetryPolicy {
    val name: String

    /** [failedAttempt]번째 시도가 실패한 뒤 기다릴 시간. null이면 더 시도하지 않는다 */
    fun delayAfter(
        failedAttempt: Int,
        random: Random,
    ): Double?

    /** 재시도하지 않는다. 재시도 증폭률의 기준선이다 */
    data object NoRetry : RetryPolicy {
        override val name = "none"

        override fun delayAfter(
            failedAttempt: Int,
            random: Random,
        ): Double? = null
    }

    /** 항상 같은 간격으로 다시 보낸다 */
    data class Fixed(
        val interval: Double,
        val maxAttempts: Int,
    ) : RetryPolicy {
        override val name = "fixed"

        override fun delayAfter(
            failedAttempt: Int,
            random: Random,
        ): Double? = if (failedAttempt >= maxAttempts) null else interval
    }

    /** 간격을 두 배씩 늘리되 [cap]을 넘지 않는다. 지터가 없어 같은 순간에 실패한 클라이언트는 같은 순간에 다시 보낸다(규약 7장의 1·2·4초) */
    data class Exponential(
        val base: Double,
        val cap: Double,
        val maxAttempts: Int,
    ) : RetryPolicy {
        override val name = "exponential"

        override fun delayAfter(
            failedAttempt: Int,
            random: Random,
        ): Double? = if (failedAttempt >= maxAttempts) null else ceiling(base, cap, failedAttempt)
    }

    /** 지수 백오프의 상한 안에서 0부터 고르게 고른다(full jitter). 같은 순간에 실패해도 다시 보내는 시각이 흩어진다 */
    data class FullJitter(
        val base: Double,
        val cap: Double,
        val maxAttempts: Int,
    ) : RetryPolicy {
        override val name = "full_jitter"

        override fun delayAfter(
            failedAttempt: Int,
            random: Random,
        ): Double? = if (failedAttempt >= maxAttempts) null else random.nextDouble() * ceiling(base, cap, failedAttempt)
    }
}

/** 지수 백오프의 [failedAttempt]번째 대기 상한. 1번째 실패 뒤가 [base]다 */
internal fun ceiling(
    base: Double,
    cap: Double,
    failedAttempt: Int,
): Double = min(cap, base * 2.0.pow(failedAttempt - 1))

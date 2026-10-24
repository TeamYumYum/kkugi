package com.nyamnyam.core.network.retry

import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.Locale

/**
 * 재시도 정책 네 가지를 같은 장애 시나리오로 돌려 지표를 CSV로 남긴다(S15P31E101-238).
 *
 * 시드 5개 기준으로 약 40초가 걸리므로 기본 검증에서는 건너뛴다. 저장소 루트에서 다음으로 실행한다. 결과는 `android/core/build/retry-sim/`에 생긴다.
 *
 * ```
 * RETRY_SIM=1 android/gradlew -p android :core:testDebugUnitTest --tests "*RetrySimulationTest" --rerun
 * ```
 *
 * 클라이언트와 서버가 같은 JVM에서 루프백으로 통신하므로 실제 네트워크 지연이 없다. 결과는 정책끼리의 상대 비교로만 읽는다.
 */
class RetrySimulationTest {
    private val policies =
        listOf(
            RetryPolicy.NoRetry,
            RetryPolicy.Fixed(interval = 2.0, maxAttempts = MAX_ATTEMPTS),
            RetryPolicy.Exponential(base = 1.0, cap = 30.0, maxAttempts = MAX_ATTEMPTS),
            RetryPolicy.FullJitter(base = 1.0, cap = 30.0, maxAttempts = MAX_ATTEMPTS),
        )

    @Test
    fun comparePolicies() {
        assumeTrue("RETRY_SIM=1일 때만 실행한다", System.getenv("RETRY_SIM") == "1")
        val seeds = System.getenv("RETRY_SIM_SEEDS")?.toInt() ?: 5
        val out = File("build/retry-sim").apply { mkdirs() }

        // 첫 실행은 JIT와 연결 준비로 느리므로 버린다
        simulate(RetryPolicy.NoRetry, seed = -1)

        val results = policies.flatMap { policy -> (0 until seeds).map { seed -> simulate(policy, seed) } }

        for (result in results) {
            // 클라이언트가 센 시도와 서버가 받은 요청이 같아야 숨은 재시도가 없다
            assertEquals(result.policy.name, result.attempts - result.ioErrors, result.arrivals.size)
        }
        File(out, "summary.csv").writeText(summaryCsv(results))
        File(out, "timeline.csv").writeText(timelineCsv(results.filter { it.seed == 0 }))
        println(File(out, "summary.csv").readText())
    }

    private fun summaryCsv(results: List<SimulationResult>) =
        buildString {
            appendLine(
                "policy,seed,clients,attempts,io_errors,amplification,success_rate," +
                    "peak_after_recovery_per_100ms,last_success_s,p95_wait_s",
            )
            for (r in results) {
                appendLine(
                    listOf(
                        r.policy.name,
                        r.seed,
                        r.scenario.clients,
                        r.attempts,
                        r.ioErrors,
                        format(r.amplification),
                        format(r.successRate),
                        r.peakAfterRecovery,
                        r.lastSuccessAt?.let(::format).orEmpty(),
                        format(r.p95Wait),
                    ).joinToString(","),
                )
            }
        }

    private fun timelineCsv(results: List<SimulationResult>) =
        buildString {
            appendLine("policy,bucket_start_s,arrivals,accepted")
            for (r in results) {
                for ((start, arrivals, accepted) in r.timeline()) {
                    appendLine("${r.policy.name},${format(start)},$arrivals,$accepted")
                }
            }
        }

    private fun format(value: Double) = String.format(Locale.ROOT, "%.3f", value)

    private companion object {
        /** 규약 7장의 최대 3회 재시도는 10초 장애를 넘기지 못하므로, 회복 구간을 보려고 늘렸다 */
        const val MAX_ATTEMPTS = 6
    }
}

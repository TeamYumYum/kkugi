package com.nyamnyam.core.network.retry

import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import java.io.IOException
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.random.Random

/**
 * 장애 뒤 회복 구간에서 재시도 정책이 서버에 주는 부하를 비교하는 시뮬레이션(S15P31E101-238).
 *
 * 클라이언트 [Scenario.clients]개가 [Scenario.startSpread] 안에 한 번씩 요청을 시작한다. 서버는 [Scenario.outage] 동안 모두 503을 돌려주고,
 * 그 뒤에는 [Scenario.bucket]마다 [Scenario.capacityPerSecond]에 비례한 수만 받고 나머지는 503으로 거절한다. 과부하에서 요청을 버리는 서버를 흉내 낸 것이다.
 * 시간은 논리 초로 적고 [Scenario.realMillisPerSecond]로 줄여 실제로 기다린다. 대기 시간끼리의 비율이 같으므로 부하 모양은 바뀌지 않는다.
 */
data class Scenario(
    val clients: Int = 300,
    val startSpread: Double = 1.0,
    val outage: Double = 10.0,
    val capacityPerSecond: Int = 50,
    val bucket: Double = 0.1,
    val realMillisPerSecond: Long = 100,
)

/** 서버에 도착한 요청 하나. [accepted]가 false면 503으로 거절했다 */
data class Arrival(
    val at: Double,
    val accepted: Boolean,
)

/** 클라이언트 하나의 결과. [ioErrors]는 서버에 닿지 못한 시도 수다 */
data class ClientOutcome(
    val startedAt: Double,
    val endedAt: Double,
    val attempts: Int,
    val ioErrors: Int,
    val succeeded: Boolean,
)

data class SimulationResult(
    val policy: RetryPolicy,
    val seed: Int,
    val scenario: Scenario,
    val arrivals: List<Arrival>,
    val outcomes: List<ClientOutcome>,
) {
    val attempts = outcomes.sumOf { it.attempts }
    val ioErrors = outcomes.sumOf { it.ioErrors }
    val successRate = outcomes.count { it.succeeded }.toDouble() / outcomes.size

    /** 시도 수 ÷ 클라이언트 수. 재시도가 없으면 1이다 */
    val amplification = attempts.toDouble() / outcomes.size

    /** 회복 뒤 한 구간([Scenario.bucket])에 도착한 요청 수의 최댓값 */
    val peakAfterRecovery =
        arrivals
            .filter { it.at >= scenario.outage }
            .groupingBy { floor(it.at / scenario.bucket).toLong() }
            .eachCount()
            .values
            .maxOrNull() ?: 0

    /** 마지막 클라이언트가 성공한 시각. 아무도 성공하지 못하면 null이다 */
    val lastSuccessAt = outcomes.filter { it.succeeded }.maxOfOrNull { it.endedAt }

    /** 클라이언트가 첫 시도부터 성공하거나 포기할 때까지 걸린 시간의 p95 */
    val p95Wait = percentile(outcomes.map { it.endedAt - it.startedAt }, 0.95)

    /** 구간별 도착 수와 받아들인 수. 그래프용이다 */
    fun timeline(): List<Triple<Double, Int, Int>> {
        val byBucket = arrivals.groupBy { floor(it.at / scenario.bucket).toLong() }
        val last = byBucket.keys.maxOrNull() ?: return emptyList()
        return (0..last).map { index ->
            val inBucket = byBucket[index].orEmpty()
            Triple(index * scenario.bucket, inBucket.size, inBucket.count { it.accepted })
        }
    }
}

internal fun percentile(
    values: List<Double>,
    p: Double,
): Double {
    val sorted = values.sorted()
    return sorted[(ceil(p * sorted.size).toInt() - 1).coerceIn(sorted.indices)]
}

/** 같은 [seed]면 클라이언트마다 같은 시작 시각과 같은 지터 순서를 쓴다. 스레드 실행 순서와 관계없이 정책끼리 같은 조건을 받게 하기 위해서다 */
fun simulate(
    policy: RetryPolicy,
    seed: Int,
    scenario: Scenario = Scenario(),
): SimulationResult {
    val clock = ScaledClock(scenario.realMillisPerSecond)
    val server = MockWebServer()
    val arrivals = ConcurrentLinkedQueue<Arrival>()
    server.dispatcher = OverloadedServer(clock, scenario, arrivals)
    server.start()
    // 모든 클라이언트가 연결을 계속 쓰게 풀을 넉넉히 둔다. OkHttp가 연결 실패를 몰래 다시 보내지 않게 끈다
    val client =
        OkHttpClient
            .Builder()
            .connectionPool(ConnectionPool(scenario.clients, 1, TimeUnit.MINUTES))
            .retryOnConnectionFailure(false)
            .build()
    val request = Request.Builder().url(server.url("/")).build()
    val pool = Executors.newFixedThreadPool(scenario.clients)
    try {
        clock.start()
        val futures =
            (0 until scenario.clients).map { index ->
                pool.submit<ClientOutcome> {
                    val random = Random(seed * 1_000_003 + index)
                    clock.sleepUntil(random.nextDouble() * scenario.startSpread)
                    runClient(client, request, policy, random, clock)
                }
            }
        val outcomes = futures.map { it.get() }
        return SimulationResult(policy, seed, scenario, arrivals.sortedBy { it.at }, outcomes)
    } finally {
        pool.shutdownNow()
        client.connectionPool.evictAll()
        server.shutdown()
    }
}

private fun runClient(
    client: OkHttpClient,
    request: Request,
    policy: RetryPolicy,
    random: Random,
    clock: ScaledClock,
): ClientOutcome {
    val startedAt = clock.now()
    var ioErrors = 0
    var attempt = 0
    while (true) {
        attempt++
        val succeeded =
            try {
                client.newCall(request).execute().use { it.code == 200 }
            } catch (e: IOException) {
                ioErrors++
                false
            }
        if (succeeded) return ClientOutcome(startedAt, clock.now(), attempt, ioErrors, true)
        val delay = policy.delayAfter(attempt, random) ?: return ClientOutcome(startedAt, clock.now(), attempt, ioErrors, false)
        clock.sleep(delay)
    }
}

/** 장애 구간에는 모두 거절하고, 그 뒤에는 구간마다 처리량만큼만 받는다 */
private class OverloadedServer(
    private val clock: ScaledClock,
    private val scenario: Scenario,
    private val arrivals: ConcurrentLinkedQueue<Arrival>,
) : Dispatcher() {
    private val perBucket = (scenario.capacityPerSecond * scenario.bucket).toInt()
    private var currentBucket = -1L
    private var acceptedInBucket = 0

    override fun dispatch(request: RecordedRequest): MockResponse {
        val at = clock.now()
        val accepted =
            synchronized(this) {
                if (at < scenario.outage) return@synchronized false
                val bucket = floor(at / scenario.bucket).toLong()
                if (bucket != currentBucket) {
                    currentBucket = bucket
                    acceptedInBucket = 0
                }
                (acceptedInBucket < perBucket).also { if (it) acceptedInBucket++ }
            }
        arrivals.add(Arrival(at, accepted))
        return MockResponse().setResponseCode(if (accepted) 200 else 503)
    }
}

/** 논리 초를 실제 시간으로 줄여 잰다 */
private class ScaledClock(
    private val realMillisPerSecond: Long,
) {
    private var startNanos = 0L

    fun start() {
        startNanos = System.nanoTime()
    }

    fun now(): Double = (System.nanoTime() - startNanos) / (realMillisPerSecond * 1_000_000.0)

    fun sleep(seconds: Double) = sleepUntil(now() + seconds)

    fun sleepUntil(at: Double) {
        val remainingNanos = ((at - now()) * realMillisPerSecond * 1_000_000).toLong()
        if (remainingNanos > 0) TimeUnit.NANOSECONDS.sleep(remainingNanos)
    }
}

package com.nyamnyam.feature.growth.data

import com.nyamnyam.feature.growth.data.model.EntranceMemory
import com.nyamnyam.feature.growth.data.model.GrowthSamples
import com.nyamnyam.feature.growth.data.model.GrowthSummary
import kotlinx.coroutines.CompletableDeferred
import java.time.LocalDate

/**
 * ViewModel 단위 테스트에서 생성자로 넘기는 대역(Hilt 없이, ADR-06).
 *
 * @property summary [loadSummary]가 돌려줄 값
 * @property error null이 아니면 [loadSummary]가 이 예외를 던진다
 * @property gate null이 아니면 [loadSummary]가 이 값이 완료될 때까지 기다린다. 로딩 중 상태를 확인할 때 쓴다
 * @property memory [entranceMemory]가 돌려줄 값. [rememberEntrance]가 갱신한다
 */
class FakeGrowthRepository(
    var summary: GrowthSummary = GrowthSamples.ongoing,
    var error: Exception? = null,
    var gate: CompletableDeferred<Unit>? = null,
    var memory: EntranceMemory = EntranceMemory(lastSeenOn = null, celebratedWeek = null),
) : GrowthRepository {
    /** [rememberEntrance]가 불린 횟수 */
    var rememberCount = 0
        private set

    override suspend fun loadSummary(): GrowthSummary {
        gate?.await()
        error?.let { throw it }
        return summary
    }

    override suspend fun entranceMemory(): EntranceMemory = memory

    override suspend fun rememberEntrance(
        seenOn: LocalDate,
        celebratedWeek: LocalDate?,
        dietDays: Int,
        dietLongestDays: Int,
    ) {
        rememberCount++
        memory =
            EntranceMemory(
                lastSeenOn = seenOn,
                celebratedWeek = celebratedWeek ?: memory.celebratedWeek,
                lastSeenDietDays = dietDays,
                lastSeenDietLongestDays = dietLongestDays,
            )
    }
}

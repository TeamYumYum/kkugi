package com.nyamnyam.feature.growth.data

import com.nyamnyam.feature.growth.data.model.GrowthSamples
import com.nyamnyam.feature.growth.data.model.GrowthSummary
import kotlinx.coroutines.CompletableDeferred

/**
 * ViewModel 단위 테스트에서 생성자로 넘기는 대역(Hilt 없이, ADR-06).
 *
 * @property summary [loadSummary]가 돌려줄 값
 * @property error null이 아니면 [loadSummary]가 이 예외를 던진다
 * @property gate null이 아니면 [loadSummary]가 이 값이 완료될 때까지 기다린다. 로딩 중 상태를 확인할 때 쓴다
 */
class FakeGrowthRepository(
    var summary: GrowthSummary = GrowthSamples.ongoing,
    var error: Exception? = null,
    var gate: CompletableDeferred<Unit>? = null,
) : GrowthRepository {
    override suspend fun loadSummary(): GrowthSummary {
        gate?.await()
        error?.let { throw it }
        return summary
    }
}

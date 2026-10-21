package com.nyamnyam.feature.home.data

import com.nyamnyam.feature.home.data.model.HomeStreaks
import kotlinx.coroutines.CompletableDeferred
import java.time.Instant

/**
 * ViewModel 단위 테스트에서 생성자로 넘기는 대역(Hilt 없이, ADR-06).
 *
 * @property streaks [loadStreaks]가 돌려줄 값
 * @property error null이 아니면 [loadStreaks]가 이 예외를 던진다
 * @property gate null이 아니면 [loadStreaks]가 이 값이 완료될 때까지 기다린다. 불러오는 중 상태를 확인할 때 쓴다
 */
class FakeHomeRepository(
    var streaks: HomeStreaks = streaksAt(dietDays = 7, workoutWeeks = 2, loadedAt = "2026-10-21T03:05:00Z"),
    var error: Exception? = null,
    var gate: CompletableDeferred<Unit>? = null,
) : HomeRepository {
    /** [loadStreaks]가 불린 횟수 */
    var calls: Int = 0
        private set

    override suspend fun loadStreaks(): HomeStreaks {
        calls++
        gate?.await()
        error?.let { throw it }
        return streaks
    }

    companion object {
        fun streaksAt(
            dietDays: Int,
            workoutWeeks: Int,
            loadedAt: String,
        ): HomeStreaks = HomeStreaks(started = true, dietDays = dietDays, workoutWeeks = workoutWeeks, loadedAt = Instant.parse(loadedAt))
    }
}

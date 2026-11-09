package com.nyamnyam.feature.coaching.data

import com.nyamnyam.feature.coaching.data.model.RecalcResult
import com.nyamnyam.feature.coaching.data.model.TargetBasis
import com.nyamnyam.feature.coaching.data.model.TargetCalorie
import com.nyamnyam.feature.coaching.data.model.TargetCalorieLoad
import com.nyamnyam.feature.coaching.data.model.TargetChangeResult

/** 목표 칼로리 화면 테스트용 대역. 결과를 차례로 돌려주고 받은 값을 기록한다. */
class FakeTargetCalorieRepository(
    loads: List<TargetCalorieLoad> = listOf(TargetCalorieLoad.Loaded(TARGET)),
    private val change: (Int) -> TargetChangeResult = { TargetChangeResult.Saved(TARGET.copy(targetKcal = it, manualTarget = true)) },
    private val recalc: RecalcResult = RecalcResult.Done,
    private val dismiss: RecalcResult = RecalcResult.Done,
) : TargetCalorieRepository {
    private val loads = ArrayDeque(loads)
    private var lastLoad: TargetCalorieLoad = loads.last()
    var loadCount = 0
    val changed = mutableListOf<Int>()
    var recalcCount = 0
    var dismissCount = 0

    override suspend fun load(): TargetCalorieLoad {
        loadCount++
        lastLoad = loads.removeFirstOrNull() ?: lastLoad
        return lastLoad
    }

    override suspend fun changeTarget(targetKcal: Int): TargetChangeResult {
        changed += targetKcal
        return change(targetKcal)
    }

    override suspend fun recalculate(): RecalcResult {
        recalcCount++
        return recalc
    }

    override suspend fun dismissRecalc(): RecalcResult {
        dismissCount++
        return dismiss
    }

    companion object {
        val BASIS =
            TargetBasis(
                avgIntakeKcal = 1950,
                loggedDays = 12,
                weighIns = 7,
                weightKgPerWeek = -0.14,
                estimatedTdeeKcal = 2100,
                holdReason = null,
                goalCheckNeeded = false,
            )
        val TARGET =
            TargetCalorie(targetKcal = 1600, recommendedKcal = 1600, manualTarget = false, range = 1280..1920, basis = BASIS)
    }
}

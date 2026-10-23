package com.nyamnyam.feature.coaching.data

import com.nyamnyam.feature.coaching.data.model.WeightRecord
import com.nyamnyam.feature.coaching.data.model.WeightRecordsLoad
import com.nyamnyam.feature.coaching.data.model.WeightSaveResult
import kotlinx.coroutines.CompletableDeferred
import java.math.BigDecimal
import java.time.LocalDate

/**
 * ViewModel 단위 테스트에서 생성자로 넘기는 대역(Hilt 없이, ADR-06).
 *
 * @property loadResult [load]가 돌려줄 값
 * @property saveResult [recordToday]가 돌려줄 값. null이면 받은 값으로 오늘 기록을 새로 만든 것처럼 답한다
 * @property gate null이 아니면 [load]가 이 값이 완료될 때까지 기다린다. 로딩 중 상태를 확인할 때 쓴다
 */
class FakeWeightRecordRepository(
    var loadResult: WeightRecordsLoad = WeightRecordsLoad.Loaded(TODAY, emptyList(), fallbackWeightKg = BigDecimal("61.4")),
    var saveResult: WeightSaveResult? = null,
    var gate: CompletableDeferred<Unit>? = null,
) : WeightRecordRepository {
    val savedValues = mutableListOf<BigDecimal>()

    override suspend fun load(): WeightRecordsLoad {
        gate?.await()
        return loadResult
    }

    override suspend fun recordToday(weightKg: BigDecimal): WeightSaveResult {
        savedValues += weightKg
        return saveResult ?: WeightSaveResult.Saved(WeightRecord(TODAY, weightKg), created = true)
    }

    companion object {
        /** 2026-10-22 목요일 */
        val TODAY: LocalDate = LocalDate.of(2026, 10, 22)

        fun loaded(
            vararg records: WeightRecord,
            fallback: BigDecimal? = null,
        ): WeightRecordsLoad.Loaded = WeightRecordsLoad.Loaded(TODAY, records.toList(), fallbackWeightKg = fallback)
    }
}

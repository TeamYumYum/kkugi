package com.nyamnyam.feature.growth.data

import com.nyamnyam.feature.growth.data.model.EntranceMemory
import java.time.LocalDate

/** [DefaultGrowthRepository] 테스트용 기기 저장소 대역. 메모리에만 둔다. */
class InMemoryGrowthEntranceStore(
    var memory: EntranceMemory = EntranceMemory(lastSeenOn = null, celebratedWeek = null),
) : GrowthEntranceStore {
    override suspend fun read(): EntranceMemory = memory

    override suspend fun remember(
        seenOn: LocalDate,
        celebratedWeek: LocalDate?,
    ) {
        memory = EntranceMemory(lastSeenOn = seenOn, celebratedWeek = celebratedWeek ?: memory.celebratedWeek)
    }
}

package com.nyamnyam.feature.growth.data

import com.nyamnyam.feature.growth.data.model.EntranceMemory
import java.time.LocalDate

/** [DefaultGrowthRepository] 테스트용 기기 저장소 대역. 메모리에만 둔다. */
class InMemoryGrowthEntranceStore(
    var memory: EntranceMemory = EntranceMemory(lastSeenOn = null, celebratedWeek = null),
) : GrowthEntranceStore {
    /** 회원을 가르는 동작은 [SharedPreferencesGrowthEntranceStore]가 하므로 대역은 받은 값을 그대로 돌려준다 */
    override suspend fun read(memberId: Long?): EntranceMemory = memory

    override suspend fun remember(
        memberId: Long?,
        seenOn: LocalDate,
        celebratedWeek: LocalDate?,
        dietDays: Int,
        dietLongestDays: Int,
        workoutWeeks: Int?,
        workoutLongestWeeks: Int?,
    ) {
        memory =
            memory.copy(
                lastSeenOn = seenOn,
                celebratedWeek = celebratedWeek ?: memory.celebratedWeek,
                lastSeenDietDays = dietDays,
                lastSeenDietLongestDays = dietLongestDays,
                lastSeenWorkoutWeeks = workoutWeeks ?: memory.lastSeenWorkoutWeeks,
                lastSeenWorkoutLongestWeeks = workoutLongestWeeks ?: memory.lastSeenWorkoutLongestWeeks,
            )
    }

    override suspend fun rememberShownBadges(
        memberId: Long?,
        codes: Set<String>,
    ) {
        memory = memory.copy(shownBadgeCodes = memory.shownBadgeCodes.orEmpty() + codes)
    }
}

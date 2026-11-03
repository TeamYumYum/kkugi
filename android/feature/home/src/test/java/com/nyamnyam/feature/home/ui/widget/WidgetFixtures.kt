package com.nyamnyam.feature.home.ui.widget

import com.nyamnyam.core.auth.CurrentMemberProvider
import com.nyamnyam.core.auth.MemberSession
import com.nyamnyam.core.auth.MemberSessionStore
import com.nyamnyam.core.workout.TodayWorkout
import com.nyamnyam.core.workout.TodayWorkoutReader
import com.nyamnyam.feature.home.data.HomeWidgetCache
import com.nyamnyam.feature.home.data.model.HomeWidgetSnapshot
import java.time.Instant
import java.time.LocalDate

internal object WidgetFixtures {
    const val MEMBER = 7L

    fun snapshot(
        memberId: Long = MEMBER,
        date: String = "2026-11-02",
        intake: Int = 650,
        loadedAt: String = "2026-11-02T03:40:00Z",
    ) = HomeWidgetSnapshot(
        memberId = memberId,
        date = LocalDate.parse(date),
        goalReady = true,
        targetKcal = 2000,
        intakeKcal = intake,
        dietDays = 5,
        workoutWeeks = 2,
        loadedAt = Instant.parse(loadedAt),
    )
}

internal class FakeHomeWidgetCache(
    private var stored: HomeWidgetSnapshot? = null,
) : HomeWidgetCache {
    var writes = 0
        private set

    override suspend fun read(): HomeWidgetSnapshot? = stored

    override suspend fun write(snapshot: HomeWidgetSnapshot) {
        writes++
        stored = snapshot
    }

    override suspend fun clear() {
        stored = null
    }
}

/** 부를 때마다 [ids]의 다음 값을 돌려준다. 마지막 값은 계속 돌려준다 */
internal class SequenceMemberProvider(
    private vararg val ids: Long?,
) : CurrentMemberProvider {
    private var index = 0

    override suspend fun currentMemberId(): Long? = ids[minOf(index++, ids.lastIndex)]
}

internal class FakeSessionStore(
    private val onboarded: Boolean = true,
) : MemberSessionStore {
    override suspend fun read(): MemberSession = MemberSession(onboarded = onboarded, memberId = WidgetFixtures.MEMBER)

    override suspend fun update(transform: (MemberSession) -> MemberSession) = Unit
}

/** 오늘 운동 읽기 대역(S15P31E101-449). [error]가 있으면 던진다 */
internal class FakeTodayWorkoutReader(
    private val result: TodayWorkout = TodayWorkout.None,
    private val error: Exception? = null,
) : TodayWorkoutReader {
    var reads = 0
        private set

    override suspend fun read(): TodayWorkout {
        reads++
        error?.let { throw it }
        return result
    }
}

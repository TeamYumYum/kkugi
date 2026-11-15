package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.badge.ShownBadgeStore
import javax.inject.Inject

/**
 * 운동 종료 화면이 시트로 보여 준 배지를 "본 배지" 기록에 남긴다(S15P31E101-675).
 * 성장 탭이 같은 기록을 읽으므로, 여기서 본 배지를 성장 탭이 다시 띄우지 않는다.
 */
interface WorkoutBadgeRepository {
    /** 기록이 이미 있을 때만 더한다. 이유는 [ShownBadgeStore.rememberIfStarted]에 있다 */
    suspend fun markShown(codes: Set<String>)
}

class DefaultWorkoutBadgeRepository
    @Inject
    constructor(
        private val shownBadges: ShownBadgeStore,
    ) : WorkoutBadgeRepository {
        override suspend fun markShown(codes: Set<String>) = shownBadges.rememberIfStarted(codes)
    }

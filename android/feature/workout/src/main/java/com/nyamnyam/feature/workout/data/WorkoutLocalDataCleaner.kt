package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.auth.MemberLocalDataCleaner
import com.nyamnyam.core.database.RoutineCacheDao
import com.nyamnyam.core.database.WorkoutScheduleCacheDao
import com.nyamnyam.core.database.WorkoutSessionDao
import javax.inject.Inject

/**
 * 회원이 탈퇴할 때 이 폰의 Workout 로컬 데이터를 지운다(REQ-MEMBER-10, S15P31E101-286 설계 결정 5·6).
 * 그 회원의 운동 세션은 진행 중·미전송·저장 완료와 관계없이 모두 지우고, 루틴·일정 사본은 로그인한 회원의 것이므로 모두 지운다.
 * 다른 회원의 숨긴 세션과 운동 카탈로그(회원 데이터가 아니다)는 남긴다.
 */
class WorkoutLocalDataCleaner
    @Inject
    constructor(
        private val sessionDao: WorkoutSessionDao,
        private val routineCacheDao: RoutineCacheDao,
        private val scheduleCacheDao: WorkoutScheduleCacheDao,
    ) : MemberLocalDataCleaner {
        override suspend fun clear(memberId: Long) {
            sessionDao.deleteAllOfMember(memberId)
            routineCacheDao.deleteAll()
            scheduleCacheDao.deleteAll()
        }
    }

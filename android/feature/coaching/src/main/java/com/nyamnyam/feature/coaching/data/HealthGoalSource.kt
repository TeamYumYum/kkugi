package com.nyamnyam.feature.coaching.data

import com.nyamnyam.core.network.ApiException
import com.nyamnyam.core.network.apiCall
import com.nyamnyam.core.network.service.MemberService
import com.nyamnyam.feature.coaching.data.model.HealthGoal
import javax.inject.Inject

/**
 * 지금 회원의 건강 목표를 읽는 곳. 리포트 응답에는 건강 목표가 없어서 프로필 조회(`GET /api/v1/members/me/profile`)로 읽는다.
 * 리포트 주가 아니라 지금의 목표다. 그 사이 목표를 바꿨으면 체중 칩 색이 그 주 기준과 다를 수 있다(2026-11-03 사용자 결정).
 */
fun interface HealthGoalSource {
    /** 읽지 못하면 null이다. 체중 칩은 그때 중립 색이다 */
    suspend fun current(): HealthGoal?
}

class RemoteHealthGoalSource
    @Inject
    constructor(
        private val service: MemberService,
    ) : HealthGoalSource {
        override suspend fun current(): HealthGoal? =
            try {
                HealthGoal.valueOf(apiCall({ service.getProfile() }) { it.data }.healthGoal.value)
            } catch (e: ApiException) {
                null
            } catch (e: IllegalArgumentException) {
                null
            }
    }

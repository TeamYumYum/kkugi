package com.nyamnyam.feature.workout.data

import com.nyamnyam.core.auth.MemberLocalDataCleaner
import javax.inject.Inject

/**
 * 로그아웃·인증 만료·탈퇴 때 AI 추천 설문 초안을 지운다(S15P31E101-735). 다음에 로그인한 회원에게 앞 회원의 입력이 보이지 않게 한다.
 * 초안은 메모리에만 있어 네트워크를 쓰지 않는다
 */
class AiSurveyDraftCleaner
    @Inject
    constructor(
        private val repository: AiRoutineRecommendationRepository,
    ) : MemberLocalDataCleaner {
        override suspend fun clear(memberId: Long) {
            repository.surveyDraft = null
        }

        override suspend fun clearOnSignOut() {
            repository.surveyDraft = null
        }
    }

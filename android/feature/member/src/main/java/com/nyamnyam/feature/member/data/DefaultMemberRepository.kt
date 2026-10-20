package com.nyamnyam.feature.member.data

import com.nyamnyam.feature.member.data.model.OnboardingProfile
import com.nyamnyam.feature.member.data.model.OnboardingResult
import javax.inject.Inject

/**
 * [MemberRepository] 구현. 데이터 소스는 생성자로 받는다(Hilt). feature 모듈은 Room을 쓰지 않는다
 * (규칙 feature-no-room, ADR-03: 로컬 저장은 :core의 Workout 테이블만).
 *
 * 온보딩은 아직 서버 없이 동작한다. 온보딩 API(S15P31E101-33)와 로그인(S15P31E101-133)이 병합되면 후속 작업이
 * [completeOnboarding]을 API 호출로, [suggestedNickname]을 로그인 결과의 이름으로 바꾼다.
 */
class DefaultMemberRepository
    @Inject
    constructor() : MemberRepository {
        override suspend fun load(): List<String> = emptyList()

        override suspend fun suggestedNickname(): String? = null

        override suspend fun completeOnboarding(profile: OnboardingProfile): OnboardingResult = OnboardingResult.Completed
    }

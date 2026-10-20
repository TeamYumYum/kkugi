package com.nyamnyam.feature.member.data

import com.nyamnyam.feature.member.data.model.OnboardingProfile
import com.nyamnyam.feature.member.data.model.OnboardingResult

/**
 * ViewModel이 의존하는 유일한 데이터 창구(ADR-04, 규칙 viewmodel-repository-only).
 * 원격(:core의 Retrofit 서비스)·로컬 데이터 소스와 DTO ↔ 모델 매핑은 구현([DefaultMemberRepository])에 숨긴다.
 * 반환 타입은 :core의 순수 Kotlin 모델로 바꾼다.
 */
interface MemberRepository {
    suspend fun load(): List<String>

    /**
     * 온보딩 닉네임 입력란에 미리 채울 이름. 카카오·구글 로그인 결과가 이름을 주면 그 이름이고, 없으면 null이다(Q-MEMBER-07).
     * 서버는 소셜 계정의 이름을 보관하지 않으므로 로그인한 폰이 가진 값이다(모델 문서 4장).
     */
    suspend fun suggestedNickname(): String?

    /** 온보딩을 마친다(REQ-MEMBER-05·06). 네트워크나 서버 실패는 예외 대신 [OnboardingResult.Failure]로 돌려준다. */
    suspend fun completeOnboarding(profile: OnboardingProfile): OnboardingResult
}

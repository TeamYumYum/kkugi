package com.nyamnyam.feature.member.data

import com.nyamnyam.feature.member.data.model.OnboardingProfile
import com.nyamnyam.feature.member.data.model.OnboardingResult
import kotlinx.coroutines.CompletableDeferred

/**
 * ViewModel 단위 테스트에서 생성자로 넘기는 대역(Hilt 없이, ADR-06).
 *
 * @property suggestedNickname [suggestedNickname]이 돌려줄 값
 * @property onboardingResults [completeOnboarding]이 차례로 돌려줄 결과. 마지막 값은 그 뒤에도 계속 돌려준다
 * @property gate null이 아니면 [completeOnboarding]이 이 값이 완료될 때까지 기다린다. 제출 중 상태를 확인할 때 쓴다
 */
class FakeMemberRepository(
    var items: List<String> = emptyList(),
    var suggestedNickname: String? = null,
    var onboardingResults: List<OnboardingResult> = listOf(OnboardingResult.Completed),
    var gate: CompletableDeferred<Unit>? = null,
) : MemberRepository {
    /** [completeOnboarding]에 넘어온 값. 부른 순서대로 쌓인다 */
    val submittedProfiles = mutableListOf<OnboardingProfile>()

    override suspend fun load(): List<String> = items

    override suspend fun suggestedNickname(): String? = suggestedNickname

    override suspend fun completeOnboarding(profile: OnboardingProfile): OnboardingResult {
        submittedProfiles += profile
        gate?.await()
        return onboardingResults[minOf(submittedProfiles.lastIndex, onboardingResults.lastIndex)]
    }
}

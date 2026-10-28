package com.nyamnyam.feature.member.data

import com.nyamnyam.feature.member.data.model.ActivityLevel
import com.nyamnyam.feature.member.data.model.AvatarChangeResult
import com.nyamnyam.feature.member.data.model.Gender
import com.nyamnyam.feature.member.data.model.HealthGoal
import com.nyamnyam.feature.member.data.model.LatestWeightResult
import com.nyamnyam.feature.member.data.model.LoginResult
import com.nyamnyam.feature.member.data.model.MemberProfile
import com.nyamnyam.feature.member.data.model.OnboardingProfile
import com.nyamnyam.feature.member.data.model.OnboardingResult
import com.nyamnyam.feature.member.data.model.ProfileAvatar
import com.nyamnyam.feature.member.data.model.ProfileLoadResult
import com.nyamnyam.feature.member.data.model.ProfileUpdateResult
import com.nyamnyam.feature.member.data.model.SocialProvider
import com.nyamnyam.feature.member.data.model.StartDestination
import com.nyamnyam.feature.member.data.model.WithdrawalResult
import kotlinx.coroutines.CompletableDeferred
import java.math.BigDecimal
import java.time.LocalDate

/**
 * ViewModel 단위 테스트에서 생성자로 넘기는 대역(Hilt 없이, ADR-06).
 *
 * @property suggestedNickname [suggestedNickname]이 돌려줄 값
 * @property onboardingResults [completeOnboarding]이 차례로 돌려줄 결과. 마지막 값은 그 뒤에도 계속 돌려준다.
 * null이면 낸 닉네임으로 [OnboardingResult.Completed]를 돌려준다
 * @property gate null이 아니면 [completeOnboarding]이 이 값이 완료될 때까지 기다린다. 제출 중 상태를 확인할 때 쓴다
 * @property loginResult [login]과 [loginWithReviewAccount]가 돌려줄 결과
 * @property lastLoginProvider [lastLoginProvider]가 돌려줄 값
 * @property startDestination [startDestination]이 돌려줄 값
 * @property profileLoadResults [loadProfile]이 차례로 돌려줄 결과. 마지막 값은 그 뒤에도 계속 돌려준다
 * @property profileUpdateResults [updateProfile]이 차례로 돌려줄 결과. null이면 받은 값으로 [ProfileUpdateResult.Updated]를 돌려준다
 * @property loadGate null이 아니면 [loadProfile]이 결과를 정한 뒤 이 값이 완료될 때까지 기다린다. 불러오는 중 상태를 확인할 때 쓴다
 * @property updateGate null이 아니면 [updateProfile]이 이 값이 완료될 때까지 기다린다. 저장 중 상태를 확인할 때 쓴다
 * @property expiredNotice [takeExpiredNotice]가 돌려줄 값. 한 번 읽으면 거짓이 된다
 * @property logoutGate null이 아니면 [logout]이 이 값이 완료될 때까지 기다린다. 로그아웃 중 상태를 확인할 때 쓴다
 * @property withdrawalResults [withdraw]가 차례로 돌려줄 결과. 마지막 값은 그 뒤에도 계속 돌려준다
 * @property withdrawGate null이 아니면 [withdraw]가 이 값이 완료될 때까지 기다린다. 탈퇴 중 상태를 확인할 때 쓴다
 * @property withdrawnNotice [takeWithdrawnNotice]가 돌려줄 값. 한 번 읽으면 거짓이 된다
 * @property avatarChangeResults [changeAvatar]가 차례로 돌려줄 결과. null이면 고른 그림을 넣은 [SAMPLE_CHANGED_PROFILE]로 [AvatarChangeResult.Changed]를 돌려준다
 * @property avatarGate null이 아니면 [changeAvatar]가 이 값이 완료될 때까지 기다린다. 바꾸는 중 상태를 확인할 때 쓴다
 */
class FakeMemberRepository(
    var items: List<String> = emptyList(),
    var suggestedNickname: String? = null,
    var onboardingResults: List<OnboardingResult>? = null,
    var gate: CompletableDeferred<Unit>? = null,
    var loginResult: LoginResult = LoginResult.Success(onboarded = false),
    var lastLoginProvider: SocialProvider? = null,
    var startDestination: StartDestination = StartDestination.LOGIN,
    var profileLoadResults: List<ProfileLoadResult> = listOf(ProfileLoadResult.Failure),
    var profileUpdateResults: List<ProfileUpdateResult>? = null,
    var latestWeightResults: List<LatestWeightResult> = listOf(LatestWeightResult.Loaded(BigDecimal("61.4"))),
    var dailyTargetResults: List<Int?> = listOf(1850),
    var loadGate: CompletableDeferred<Unit>? = null,
    var updateGate: CompletableDeferred<Unit>? = null,
    var expiredNotice: Boolean = false,
    var logoutGate: CompletableDeferred<Unit>? = null,
    var withdrawalResults: List<WithdrawalResult> = listOf(WithdrawalResult.Withdrawn),
    var withdrawGate: CompletableDeferred<Unit>? = null,
    var withdrawnNotice: Boolean = false,
    var avatarChangeResults: List<AvatarChangeResult>? = null,
    var avatarGate: CompletableDeferred<Unit>? = null,
) : MemberRepository {
    /** [withdraw]를 부른 횟수 */
    var withdrawCalls = 0

    /** [logout]을 부른 횟수 */
    var logoutCalls = 0

    /** [login]에 넘어온 (제공자, 토큰, 표시 이름). 부른 순서대로 쌓인다 */
    val logins = mutableListOf<Triple<SocialProvider, String, String?>>()

    /** [loginWithReviewAccount]에 넘어온 아이디와 비밀번호. 부른 순서대로 쌓인다 */
    val reviewLogins = mutableListOf<Pair<String, String>>()

    /** [completeOnboarding]에 넘어온 값. 부른 순서대로 쌓인다 */
    val submittedProfiles = mutableListOf<OnboardingProfile>()

    /** [loadProfile]을 부른 횟수 */
    var profileLoads = 0
        private set

    /** [updateProfile]에 넘어온 값. 부른 순서대로 쌓인다 */
    val updatedProfiles = mutableListOf<MemberProfile>()

    override suspend fun load(): List<String> = items

    override suspend fun suggestedNickname(): String? = suggestedNickname

    override suspend fun completeOnboarding(profile: OnboardingProfile): OnboardingResult {
        submittedProfiles += profile
        gate?.await()
        val results = onboardingResults ?: return OnboardingResult.Completed(profile.nickname)
        return results[minOf(submittedProfiles.lastIndex, results.lastIndex)]
    }

    override suspend fun login(
        provider: SocialProvider,
        providerToken: String,
        socialName: String?,
    ): LoginResult {
        logins += Triple(provider, providerToken, socialName)
        return loginResult
    }

    override suspend fun loginWithReviewAccount(
        loginId: String,
        password: String,
    ): LoginResult {
        reviewLogins += loginId to password
        return loginResult
    }

    override suspend fun lastLoginProvider(): SocialProvider? = lastLoginProvider

    override suspend fun startDestination(): StartDestination = startDestination

    override suspend fun loadProfile(): ProfileLoadResult {
        profileLoads += 1
        val result = profileLoadResults[minOf(profileLoads - 1, profileLoadResults.lastIndex)]
        loadGate?.await()
        return result
    }

    /** 현재 몸무게를 읽은 횟수 */
    var latestWeightLoads = 0
        private set

    override suspend fun loadLatestWeight(): LatestWeightResult {
        latestWeightLoads += 1
        return latestWeightResults[minOf(latestWeightLoads - 1, latestWeightResults.lastIndex)]
    }

    /** 하루 목표를 읽은 횟수 */
    var dailyTargetLoads = 0
        private set

    override suspend fun loadDailyTargetKcal(): Int? {
        dailyTargetLoads += 1
        return dailyTargetResults[minOf(dailyTargetLoads - 1, dailyTargetResults.lastIndex)]
    }

    override suspend fun updateProfile(profile: MemberProfile): ProfileUpdateResult {
        updatedProfiles += profile
        updateGate?.await()
        val results = profileUpdateResults ?: return ProfileUpdateResult.Updated(profile)
        return results[minOf(updatedProfiles.lastIndex, results.lastIndex)]
    }

    /** [changeAvatar]에 넘어온 그림. 부른 순서대로 쌓인다 */
    val changedAvatars = mutableListOf<ProfileAvatar>()

    override suspend fun changeAvatar(avatar: ProfileAvatar): AvatarChangeResult {
        changedAvatars += avatar
        avatarGate?.await()
        val results = avatarChangeResults ?: return AvatarChangeResult.Changed(SAMPLE_CHANGED_PROFILE.copy(avatar = avatar))
        return results[minOf(changedAvatars.lastIndex, results.lastIndex)]
    }

    override suspend fun logout() {
        logoutCalls++
        logoutGate?.await()
    }

    override suspend fun takeExpiredNotice(): Boolean = expiredNotice.also { expiredNotice = false }

    override suspend fun withdraw(): WithdrawalResult {
        withdrawCalls++
        withdrawGate?.await()
        return withdrawalResults[minOf(withdrawCalls - 1, withdrawalResults.lastIndex)]
    }

    override suspend fun takeWithdrawnNotice(): Boolean = withdrawnNotice.also { withdrawnNotice = false }
}

/** [FakeMemberRepository.changeAvatar]가 기본으로 돌려주는 프로필. 그림만 고른 값으로 바꾼다 */
private val SAMPLE_CHANGED_PROFILE =
    MemberProfile(
        nickname = "지현",
        healthGoal = HealthGoal.LOSE,
        gender = Gender.FEMALE,
        birthDate = LocalDate.of(1998, 3, 14),
        heightCm = BigDecimal("163.00"),
        startWeightKg = BigDecimal("61.40"),
        activityLevel = ActivityLevel.MODERATE,
    )

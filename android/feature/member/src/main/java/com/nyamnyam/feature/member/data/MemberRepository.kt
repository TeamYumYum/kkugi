package com.nyamnyam.feature.member.data

import com.nyamnyam.feature.member.data.model.AvatarChangeResult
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

    /**
     * 서버에 온보딩을 낸다(REQ-MEMBER-05·06). 실패는 예외 대신 결과로 돌려준다.
     * 이미 마친 회원은 [OnboardingResult.AlreadyOnboarded], 서버가 입력을 거절하면 [OnboardingResult.Rejected],
     * 토큰이 통하지 않으면 [OnboardingResult.LoginRequired], 그 밖의 실패는 [OnboardingResult.Failure]다.
     */
    suspend fun completeOnboarding(profile: OnboardingProfile): OnboardingResult

    /**
     * 소셜 SDK가 준 토큰으로 서버에 로그인한다(REQ-MEMBER-01·02). 성공하면 토큰과 온보딩 여부, 제공자, 표시 이름을 저장한다.
     * 실패는 예외 대신 [LoginResult.Failure]로 돌려준다.
     *
     * @param providerToken 카카오는 액세스 토큰, 구글은 ID 토큰(docs/design/auth.md 5.1)
     * @param socialName 소셜 계정의 표시 이름. 온보딩 닉네임 기본값으로만 쓰고 서버에는 보내지 않는다
     */
    suspend fun login(
        provider: SocialProvider,
        providerToken: String,
        socialName: String?,
    ): LoginResult

    /**
     * Play 심사용 테스트 계정으로 서버에 로그인한다(docs/design/auth.md 5.7, S15P31E101-312). 성공하면 소셜 로그인과 같이 토큰과
     * 온보딩 여부를 저장한다. 제공자는 `review`로 덮어써 "최근 로그인" 표시와 카카오 로그아웃·연결 끊기에 걸리지 않는다.
     * 실패는 예외 대신 [LoginResult.Failure]로 돌려준다.
     */
    suspend fun loginWithReviewAccount(
        loginId: String,
        password: String,
    ): LoginResult

    /** 마지막으로 로그인한 제공자. 로그인 화면의 "최근 로그인" 표시에 쓴다 */
    suspend fun lastLoginProvider(): SocialProvider?

    /** 저장된 토큰과 서버의 온보딩 여부로 앱의 첫 화면을 고른다(REQ-MEMBER-07). 서버에 닿지 않으면 폰에 남은 온보딩 여부로 고른다 */
    suspend fun startDestination(): StartDestination

    /** 서버에서 내 프로필을 읽는다(REQ-MEMBER-08). 실패는 예외 대신 [ProfileLoadResult]로 돌려준다 */
    suspend fun loadProfile(): ProfileLoadResult

    /**
     * 현재 몸무게를 읽는다. 가장 최근 체중 기록이고, 기록이 없으면 시작 체중이다(S15P31E101-237). 실패는 예외 대신 [LatestWeightResult]로
     * 돌려준다. 토큰이 통하지 않으면 [LatestWeightResult.LoginRequired], 그 밖의 실패는 [LatestWeightResult.Failure]다
     */
    suspend fun loadLatestWeight(): LatestWeightResult

    /**
     * 하루 목표 칼로리를 Coaching 계획에서 읽어 정수로 반올림한다(S15P31E101-333, Q-MEMBER-13). 마이 화면과 온보딩 마지막 화면이 쓴다.
     * 값을 못 읽으면 null이고 화면은 빈 칸으로 둔다. 로그인 이탈 판단은 함께 부르는 프로필 조회·온보딩 제출에 맡긴다
     */
    suspend fun loadDailyTargetKcal(): Int?

    /**
     * 프로필을 통째로 저장한다(REQ-MEMBER-08·09). 몸무게는 보내지 않으며 시작 체중은 바뀌지 않는다. 서버가 입력을 거절하면 [ProfileUpdateResult.Rejected],
     * 토큰이 통하지 않으면 [ProfileUpdateResult.LoginRequired], 그 밖의 실패는 [ProfileUpdateResult.Failure]다.
     */
    suspend fun updateProfile(profile: MemberProfile): ProfileUpdateResult

    /**
     * 프로필 그림만 바꾼다(Q-MEMBER-14). 다른 프로필 항목은 그대로다. 토큰이 통하지 않으면 [AvatarChangeResult.LoginRequired],
     * 온보딩 전이면 [AvatarChangeResult.OnboardingRequired], 그 밖의 실패는 [AvatarChangeResult.Failure]다
     */
    suspend fun changeAvatar(avatar: ProfileAvatar): AvatarChangeResult

    /**
     * 이 폰에서 로그아웃한다(REQ-MEMBER-04). 서버에 로그아웃을 알리고, 결과와 관계없이 토큰과 세션을 지운다. 실패를 던지지 않는다.
     * 끝나면 로그인 상태가 로그아웃이 되어 :app이 로그인 화면으로 보낸다
     */
    suspend fun logout()

    /** 로그인이 만료돼 로그아웃됐으면 참을 돌려주고 그 이유를 지운다. 로그인 화면이 만료 안내를 한 번만 보이는 데 쓴다(Q-MEMBER-03) */
    suspend fun takeExpiredNotice(): Boolean

    /**
     * 탈퇴한다(REQ-MEMBER-10, S15P31E101-286 설계 결정 3·4). 서버가 받으면 마지막 제공자가 카카오일 때 카카오 연결을 끊고(실패는 무시),
     * 이 폰의 토큰·세션·로컬 데이터를 지운다. 서버에 닿지 못하거나 서버 오류면 아무것도 지우지 않고 [WithdrawalResult.Failure]다.
     * 실패를 던지지 않는다
     */
    suspend fun withdraw(): WithdrawalResult

    /** 탈퇴로 로그아웃됐으면 참을 돌려주고 그 이유를 지운다. 로그인 화면이 탈퇴 안내를 한 번만 보이는 데 쓴다(설계 결정 8) */
    suspend fun takeWithdrawnNotice(): Boolean
}

package com.ssafy.kkugi.domain.member.model;

import static com.ssafy.kkugi.domain.member.model.BodyInfoTest.body;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import com.ssafy.kkugi.global.security.MemberRole;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

// S15P31E101-30 플랜 T28(가입)과 S15P31E101-132 플랜 T16~T21(온보딩·프로필 수정). 규칙은 엔티티가 지킨다(ADR-0016).
class MemberTest {

    static final LocalDateTime NOW = LocalDateTime.of(2026, 10, 19, 9, 0);

    @Test
    void registerStartsAsActiveUserNotOnboarded() {
        Member member = registered();

        assertThat(member.getStatus()).isEqualTo(MemberStatus.ACTIVE);
        assertThat(member.getRole()).isEqualTo(MemberRole.USER);
        assertThat(member.getOnboardedAt()).isNull();
        assertThat(member.isOnboarded()).isFalse();
        assertThat(member.getNickname()).isNull();
        assertThat(member.getProfile()).isNull();
    }

    @Test
    void socialProviderLoginPathMapsOnlySocialProviders() {
        assertThat(SocialProvider.fromLoginPath("kakao")).contains(SocialProvider.KAKAO);
        assertThat(SocialProvider.fromLoginPath("google")).contains(SocialProvider.GOOGLE);
        assertThat(SocialProvider.fromLoginPath("dev")).isEmpty();
        assertThat(SocialProvider.fromLoginPath("KAKAO")).isEmpty();
    }

    // T16
    @Test
    void completeOnboardingStoresProfileAndTime() {
        Member member = registered();

        member.completeOnboarding(Nickname.of("꾸기"), body("175.5", "70"), HealthGoal.LOSE, NOW);

        assertThat(member.isOnboarded()).isTrue();
        assertThat(member.getOnboardedAt()).isEqualTo(NOW);
        assertThat(member.getNickname()).isEqualTo(Nickname.of("꾸기"));
        assertThat(member.getProfile().getBodyInfo()).isEqualTo(body("175.5", "70"));
        assertThat(member.getProfile().getHealthGoal()).isEqualTo(HealthGoal.LOSE);
    }

    // T17
    @Test
    void secondOnboardingIsRejectedAndKeepsProfile() {
        Member member = onboarded();

        assertThatThrownBy(
                        () ->
                                member.completeOnboarding(
                                        Nickname.of("다른이름"),
                                        body("180", "80"),
                                        HealthGoal.GAIN,
                                        NOW.plusDays(1)))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.MEMBER_ALREADY_ONBOARDED);
        assertThat(member.getNickname()).isEqualTo(Nickname.of("꾸기"));
        assertThat(member.getProfile().getBodyInfo()).isEqualTo(body("175.5", "70"));
        assertThat(member.getProfile().getHealthGoal()).isEqualTo(HealthGoal.LOSE);
        assertThat(member.getOnboardedAt()).isEqualTo(NOW);
    }

    // T18
    @Test
    void updateBeforeOnboardingIsRejected() {
        Member member = registered();

        assertThatThrownBy(
                        () ->
                                member.updateProfile(
                                        Nickname.of("꾸기"), body("175.5", "70"), HealthGoal.LOSE))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.MEMBER_NOT_ONBOARDED);
        assertThat(member.getProfile()).isNull();
    }

    // 플랜 S15P31E101-230 리뷰 R1 F5. 체중 기록으로 몸무게만 맞추고, 온보딩 전이면 거절한다
    @Test
    void syncWeightChangesOnlyWeight() {
        Member member = onboarded();

        member.syncWeight(MemberWeightKg.of(new BigDecimal("64.5")));

        assertThat(member.getProfile().getBodyInfo()).isEqualTo(body("175.5", "64.5"));
        assertThat(member.getProfile().getHealthGoal()).isEqualTo(HealthGoal.LOSE);
    }

    @Test
    void syncWeightBeforeOnboardingIsRejected() {
        Member member = registered();

        assertThatThrownBy(() -> member.syncWeight(MemberWeightKg.of(new BigDecimal("64.5"))))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.MEMBER_NOT_ONBOARDED);
    }

    // T19
    @Test
    void nicknameOnlyChangeIsStoredButNotReported() {
        Member member = onboarded();

        boolean changed =
                member.updateProfile(Nickname.of("새꾸기"), body("175.5", "70"), HealthGoal.LOSE);

        assertThat(changed).isFalse();
        assertThat(member.getNickname()).isEqualTo(Nickname.of("새꾸기"));
    }

    // T20
    @Test
    void sameValuesAreNotReported() {
        Member member = onboarded();

        assertThat(
                        member.updateProfile(
                                Nickname.of("꾸기"), body("175.50", "70.00"), HealthGoal.LOSE))
                .isFalse();
    }

    // T21
    @Test
    void bodyInfoOrHealthGoalChangeIsReported() {
        Member heightChanged = onboarded();
        Member goalChanged = onboarded();

        assertThat(
                        heightChanged.updateProfile(
                                Nickname.of("꾸기"), body("176", "70"), HealthGoal.LOSE))
                .isTrue();
        assertThat(heightChanged.getProfile().getBodyInfo()).isEqualTo(body("176", "70"));
        assertThat(
                        goalChanged.updateProfile(
                                Nickname.of("꾸기"), body("175.5", "70"), HealthGoal.MAINTAIN))
                .isTrue();
        assertThat(goalChanged.getProfile().getHealthGoal()).isEqualTo(HealthGoal.MAINTAIN);
    }

    // 이탈 2. 빈 인자는 상태를 바꾸기 전에 거절한다
    @Test
    void onboardingWithMissingValueIsRejectedWithoutChange() {
        Member noTime = registered();
        Member noNickname = registered();

        assertInvalidInput(
                () ->
                        noTime.completeOnboarding(
                                Nickname.of("꾸기"), body("175.5", "70"), HealthGoal.LOSE, null));
        assertInvalidInput(
                () ->
                        noNickname.completeOnboarding(
                                null, body("175.5", "70"), HealthGoal.LOSE, NOW));
        assertInvalidInput(
                () ->
                        registered()
                                .completeOnboarding(Nickname.of("꾸기"), null, HealthGoal.LOSE, NOW));
        assertInvalidInput(
                () ->
                        registered()
                                .completeOnboarding(
                                        Nickname.of("꾸기"), body("175.5", "70"), null, NOW));
        assertThat(noTime.getProfile()).isNull();
        assertThat(noTime.isOnboarded()).isFalse();
        assertThat(noTime.getNickname()).isNull();
        assertThat(noNickname.getProfile()).isNull();
    }

    // 이탈 2
    @Test
    void updateWithMissingValueIsRejectedWithoutChange() {
        Member member = onboarded();

        assertInvalidInput(() -> member.updateProfile(null, body("176", "70"), HealthGoal.LOSE));
        assertInvalidInput(() -> member.updateProfile(Nickname.of("새꾸기"), null, HealthGoal.LOSE));
        assertInvalidInput(() -> member.updateProfile(Nickname.of("새꾸기"), body("176", "70"), null));
        assertThat(member.getNickname()).isEqualTo(Nickname.of("꾸기"));
        assertThat(member.getProfile().getBodyInfo()).isEqualTo(body("175.5", "70"));
    }

    private static void assertInvalidInput(ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_INPUT);
    }

    static Member registered() {
        return Member.register(SocialProvider.KAKAO, "12345", "a@b.c");
    }

    /** 꾸기, 키 175.5, 몸무게 70, 감량으로 온보딩을 마친 회원. */
    static Member onboarded() {
        Member member = registered();
        member.completeOnboarding(Nickname.of("꾸기"), body("175.5", "70"), HealthGoal.LOSE, NOW);
        return member;
    }
}

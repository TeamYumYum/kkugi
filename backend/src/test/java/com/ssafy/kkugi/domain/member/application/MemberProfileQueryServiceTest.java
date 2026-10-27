package com.ssafy.kkugi.domain.member.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.member.model.ActivityLevel;
import com.ssafy.kkugi.domain.member.model.BirthDate;
import com.ssafy.kkugi.domain.member.model.BodyInfo;
import com.ssafy.kkugi.domain.member.model.Gender;
import com.ssafy.kkugi.domain.member.model.HealthGoal;
import com.ssafy.kkugi.domain.member.model.HeightCm;
import com.ssafy.kkugi.domain.member.model.Member;
import com.ssafy.kkugi.domain.member.model.MemberRepository;
import com.ssafy.kkugi.domain.member.model.MemberWeightKg;
import com.ssafy.kkugi.domain.member.model.Nickname;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

// 다른 컨텍스트에 내보내는 프로필과 온보딩 여부(컨텍스트 맵 Member → Coaching).
@SpringBootTest
@Transactional
class MemberProfileQueryServiceTest {

    @Autowired private MemberProfileQueryService queryService;
    @Autowired private MemberOnboardingStatus onboardingStatus;
    @Autowired private MemberRepository memberRepository;

    @Test
    void 온보딩을_마친_회원의_프로필을_닉네임_없이_돌려준다() {
        Long memberId = save(onboarded());

        assertThat(queryService.findProfile(memberId))
                .contains(
                        new MemberProfileSnapshot(
                                "FEMALE",
                                LocalDate.of(1995, 5, 5),
                                new BigDecimal("162.50"),
                                new BigDecimal("55.00"),
                                "GAIN",
                                "VERY_ACTIVE"));
        assertThat(onboardingStatus.isOnboarded(memberId)).isTrue();
    }

    @Test
    void 온보딩_전이거나_없는_회원은_비어_있다() {
        Long memberId = save(registered());

        assertThat(queryService.findProfile(memberId)).isEmpty();
        assertThat(queryService.findProfile(Long.MAX_VALUE)).isEmpty();
        assertThat(onboardingStatus.isOnboarded(memberId)).isFalse();
        assertThat(onboardingStatus.isOnboarded(Long.MAX_VALUE)).isFalse();
    }

    // S15P31E101-282 플랜 T16. 탈퇴하면 온보딩 시각과 프로필이 지워져 다른 컨텍스트에는 없는 회원처럼 보인다
    @Test
    void 탈퇴한_회원의_프로필은_비어있다() {
        Member member = onboarded();
        member.withdraw(LocalDateTime.of(2026, 10, 27, 9, 0));
        Long memberId = save(member);

        assertThat(queryService.findProfile(memberId)).isEmpty();
        assertThat(onboardingStatus.isOnboarded(memberId)).isFalse();
        assertThat(onboardingStatus.isWithdrawn(memberId)).isTrue();
    }

    private Long save(Member member) {
        return memberRepository.saveAndFlush(member).getId();
    }

    private static Member registered() {
        return Member.register(SocialProvider.GOOGLE, UUID.randomUUID().toString(), null);
    }

    private static Member onboarded() {
        Member member = registered();
        member.completeOnboarding(
                Nickname.of("꾸기"),
                BodyInfo.of(
                        Gender.FEMALE,
                        BirthDate.of(LocalDate.of(1995, 5, 5), LocalDate.of(2026, 10, 20)),
                        HeightCm.of(new BigDecimal("162.5")),
                        MemberWeightKg.of(new BigDecimal("55")),
                        ActivityLevel.VERY_ACTIVE),
                HealthGoal.GAIN,
                LocalDateTime.of(2026, 10, 20, 9, 0));
        return member;
    }
}

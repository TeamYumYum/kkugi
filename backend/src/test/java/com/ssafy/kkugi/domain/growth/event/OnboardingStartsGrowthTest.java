package com.ssafy.kkugi.domain.growth.event;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.growth.model.GrowthRecordRepository;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingService;
import com.ssafy.kkugi.domain.member.application.MemberRegistrar;
import com.ssafy.kkugi.domain.member.application.ProfileCommand;
import com.ssafy.kkugi.domain.member.application.SocialIdentity;
import com.ssafy.kkugi.domain.member.model.ActivityLevel;
import com.ssafy.kkugi.domain.member.model.Gender;
import com.ssafy.kkugi.domain.member.model.HealthGoal;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import com.ssafy.kkugi.global.event.EventExecutorIdle;
import com.ssafy.kkugi.global.event.GrowthStartPublications;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

// 플랜 S15P31E101-154 T6. Member의 실제 온보딩 유스케이스가 발행한 이벤트를 Growth가 받아 꾸기를 시작하는지 끝에서 끝까지 확인한다.
// Member 코드는 바꾸지 않고 공개 유스케이스를 부르기만 한다. 테스트를 트랜잭션으로 감싸지 않아 커밋 뒤 핸들러가 돈다.
@org.springframework.test.context.jdbc.Sql("/growth/badge-definitions.sql")
@SpringBootTest
class OnboardingStartsGrowthTest {

    @Autowired private MemberRegistrar memberRegistrar;
    @Autowired private ThreadPoolTaskExecutor eventExecutor;
    @Autowired private MemberOnboardingService memberOnboardingService;
    @Autowired private GrowthRecordRepository growthRecordRepository;
    @Autowired private JdbcTemplate jdbc;

    private Long memberId;

    @AfterEach
    void removeGrowthRecord() {
        if (memberId != null) {
            GrowthStartPublications.deleteAfterIdle(jdbc, eventExecutor, memberId);
            growthRecordRepository
                    .findByMemberId(memberId)
                    .ifPresent(growthRecordRepository::delete);
        }
    }

    @Test
    void 온보딩_API_흐름에서_꾸기가_시작된다() {
        String providerUserId = "growth-onboarding-" + UUID.randomUUID();
        memberId =
                memberRegistrar
                        .register(
                                new SocialIdentity(
                                        SocialProvider.EMAIL_DEV, providerUserId, providerUserId))
                        .getId();
        assertThat(growthRecordRepository.findByMemberId(memberId)).isEmpty();

        memberOnboardingService.completeOnboarding(
                memberId,
                new ProfileCommand(
                        "꾸기친구",
                        HealthGoal.MAINTAIN,
                        Gender.MALE,
                        LocalDate.of(1998, 3, 2),
                        new BigDecimal("175.0"),
                        new BigDecimal("70.0"),
                        ActivityLevel.LIGHT));
        EventExecutorIdle.waitFor(eventExecutor);

        assertThat(growthRecordRepository.findByMemberId(memberId))
                .get()
                .satisfies(
                        record -> {
                            assertThat(record.getDietStreak().getCurrent()).isZero();
                            assertThat(record.getWorkoutStreak().getCurrent()).isZero();
                        });
    }
}

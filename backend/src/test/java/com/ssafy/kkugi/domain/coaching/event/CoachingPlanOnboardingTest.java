package com.ssafy.kkugi.domain.coaching.event;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingService;
import com.ssafy.kkugi.domain.member.application.MemberRegistrar;
import com.ssafy.kkugi.domain.member.application.ProfileCommand;
import com.ssafy.kkugi.domain.member.application.SocialIdentity;
import com.ssafy.kkugi.domain.member.event.MemberOnboarded;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

// 플랜 T3~T4. Member의 실제 온보딩 유스케이스가 커밋한 뒤 Coaching이 코칭 계획을 만드는지 끝에서 끝까지 확인한다.
// 테스트를 트랜잭션으로 감싸지 않아 커밋 뒤 핸들러가 돈다.
@SpringBootTest
class CoachingPlanOnboardingTest {

    @Autowired private MemberRegistrar memberRegistrar;
    @Autowired private ThreadPoolTaskExecutor eventExecutor;
    @Autowired private MemberOnboardingService memberOnboardingService;
    @Autowired private CoachingPlanOnboardingHandler handler;
    @Autowired private CoachingPlanRepository planRepository;
    @Autowired private JdbcTemplate jdbcTemplate;

    private Long memberId;

    @BeforeEach
    void onboard() {
        String providerUserId = "coaching-onboarding-" + UUID.randomUUID();
        memberId =
                memberRegistrar
                        .register(
                                new SocialIdentity(
                                        SocialProvider.EMAIL_DEV, providerUserId, providerUserId))
                        .getId();
        memberOnboardingService.completeOnboarding(
                memberId,
                new ProfileCommand(
                        "꾸기친구",
                        HealthGoal.LOSE,
                        Gender.FEMALE,
                        LocalDate.of(1996, 3, 1),
                        new BigDecimal("160.0"),
                        new BigDecimal("60.0"),
                        ActivityLevel.MODERATE));
        EventExecutorIdle.waitFor(eventExecutor);
    }

    @AfterEach
    void removePlans() {
        GrowthStartPublications.deleteAfterIdle(jdbcTemplate, eventExecutor, memberId);
        planRepository.findByMemberIdAndEndedOnIsNull(memberId).ifPresent(planRepository::delete);
        // 온보딩이 남기는 시작 체중 기록도 지워 다른 테스트에 섞이지 않게 한다(S15P31E101-230)
        jdbcTemplate.update("delete from weight_record where member_id = ?", memberId);
    }

    @Test
    void createsPlanAfterOnboarding() {
        CoachingPlan plan = planRepository.findByMemberIdAndEndedOnIsNull(memberId).orElseThrow();

        assertThat(plan.getCalcInput().gender().name()).isEqualTo("FEMALE");
        assertThat(plan.getCalcInput().birthDate()).isEqualTo(LocalDate.of(1996, 3, 1));
        assertThat(plan.getCalcInput().heightCm()).isEqualByComparingTo("160.0");
        assertThat(plan.getCalcInput().weightKg()).isEqualByComparingTo("60.0");
        assertThat(plan.getCalcInput().healthGoal().name()).isEqualTo("LOSE");
        assertThat(plan.getCalcInput().activityLevel().name()).isEqualTo("MODERATE");
        assertThat(plan.getTargetKcal()).isPositive();
        // 생년월일은 JSON 안에서 날짜 문자열이다
        assertThat(
                        jdbcTemplate.queryForObject(
                                "select calc_input from program where id = ?",
                                String.class,
                                plan.getId()))
                .contains("1996-03-01");
    }

    @Test
    void duplicateEventKeepsOnePlan() {
        Long firstId =
                planRepository.findByMemberIdAndEndedOnIsNull(memberId).orElseThrow().getId();

        handler.on(new MemberOnboarded(memberId, LocalDate.of(2026, 10, 20)));
        EventExecutorIdle.waitFor(eventExecutor);

        assertThat(planRepository.findAll())
                .filteredOn(plan -> plan.getMemberId().equals(memberId))
                .extracting(CoachingPlan::getId)
                .containsExactly(firstId);
    }
}

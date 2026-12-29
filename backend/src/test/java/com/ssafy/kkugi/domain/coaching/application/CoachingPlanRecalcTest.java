package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

import com.ssafy.kkugi.domain.coaching.model.AdjustmentBasis;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import com.ssafy.kkugi.domain.coaching.model.DailyGoal;
import com.ssafy.kkugi.domain.coaching.model.DailyGoalRepository;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingService;
import com.ssafy.kkugi.domain.member.application.MemberProfileService;
import com.ssafy.kkugi.domain.member.application.MemberRegistrar;
import com.ssafy.kkugi.domain.member.application.ProfileCommand;
import com.ssafy.kkugi.domain.member.application.ProfileUpdateCommand;
import com.ssafy.kkugi.domain.member.application.SocialIdentity;
import com.ssafy.kkugi.domain.member.model.ActivityLevel;
import com.ssafy.kkugi.domain.member.model.Gender;
import com.ssafy.kkugi.domain.member.model.HealthGoal;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import com.ssafy.kkugi.global.event.EventExecutorIdle;
import com.ssafy.kkugi.global.event.GrowthStartPublications;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

// 플랜 S15P31E101-313 T3~T11. Member의 실제 온보딩·프로필 수정이 커밋한 뒤 Coaching이 재계산 대기를 켜고, 회원의 선택을 반영하는지 끝에서
// 끝까지 본다.
// 테스트를 트랜잭션으로 감싸지 않아 커밋 뒤 핸들러와 새 트랜잭션 쓰기가 실제로 돈다. 오늘은 실제 한국 날짜다.
// H2 테스트 스키마에는 열린 버전 유일 키(생성 열)가 없어 "열린 버전 하나"는 잠금으로 차례대로 처리된 결과로 본다. 유일 키 자체는 MySQL 대체 검증으로 본다.
@SpringBootTest
class CoachingPlanRecalcTest {

    private static final BigDecimal START_WEIGHT = new BigDecimal("60.0");
    private static final LocalDateTime LONG_AGO = LocalDateTime.of(2000, 1, 1, 0, 0);

    @Autowired private MemberRegistrar memberRegistrar;
    @Autowired private MemberOnboardingService memberOnboardingService;
    @Autowired private MemberProfileService memberProfileService;
    @Autowired private CoachingPlanService planService;
    @Autowired private DailyGoalService dailyGoalService;
    @Autowired private WeightRecordService weightRecordService;
    @Autowired private CoachingMemberEraser eraser;
    @Autowired private CoachingToday today;
    @Autowired private CoachingPlanRepository planRepository;
    @Autowired private DailyGoalRepository dailyGoalRepository;
    @Autowired private DailyGoalJudgeWriter judgeWriter;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private ThreadPoolTaskExecutor eventExecutor;

    // 다시 계산은 계산 서버를 부른다(S15P31E101-499). 여기서는 기록이 없는 회원이라 유지를 돌려주고, 그러면 지금 프로필로 공식 계산한다(D2)
    @MockitoBean private PlanAdjuster adjuster;

    private Long memberId;

    @BeforeEach
    void onboard() {
        when(adjuster.adjust(any())).thenAnswer(call -> held(call.getArgument(0)));
        String providerUserId = "coaching-recalc-" + UUID.randomUUID();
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
                        START_WEIGHT,
                        ActivityLevel.MODERATE));
        EventExecutorIdle.waitFor(eventExecutor);
    }

    private static AdjustOutcome held(PlanAdjuster.Request request) {
        return new AdjustOutcome.Held(
                request.estimate(),
                AdjustmentBasis.initial(
                        request.estimate().tdeeKcal(), request.previousTargetKcal(), false));
    }

    @AfterEach
    void removeCoachingData() {
        GrowthStartPublications.deleteAfterIdle(jdbcTemplate, eventExecutor, memberId);
        eraser.erase(memberId);
    }

    @Test
    void profileChangedMarksPending() {
        changeGoalTo(HealthGoal.GAIN);

        assertThat(openPlan().isRecalcPending()).isTrue();
    }

    @Test
    void profileChangedWithoutPlan() {
        eraser.erase(memberId);

        changeGoalTo(HealthGoal.GAIN);

        assertThat(plans()).isEmpty();
    }

    @Test
    void recalculateOpensNewVersion() {
        CoachingPlan before = openPlan();
        changeGoalTo(HealthGoal.GAIN);

        planService.choose(memberId, true);

        CoachingPlan closed = planRepository.findById(before.getId()).orElseThrow();
        CoachingPlan opened = openPlan();
        assertThat(closed.getEndedOn()).isEqualTo(today.get());
        assertThat(closed.isRecalcPending()).isFalse();
        assertThat(opened.getId()).isNotEqualTo(before.getId());
        assertThat(opened.getStartedOn()).isEqualTo(today.get());
        assertThat(opened.getCalcInput().healthGoal().name()).isEqualTo("GAIN");
        assertThat(opened.getTargetKcal()).isGreaterThan(before.getTargetKcal());
        assertThat(opened.isRecalcPending()).isFalse();
        assertThat(plans()).filteredOn(plan -> plan.getEndedOn() == null).hasSize(1);
    }

    @Test
    void recalculateRetargetsTodayGoal() {
        LocalDate yesterday = today.get().minusDays(1);
        // 어제부터 열린 계획으로 두어 어제·오늘 하루 목표를 옛 값으로 만든다
        jdbcTemplate.update(
                "update program set started_on = ? where member_id = ?", yesterday, memberId);
        BigDecimal oldTarget = dailyGoalService.get(memberId, yesterday).getTargetKcal();
        dailyGoalService.get(memberId, today.get());
        changeGoalTo(HealthGoal.GAIN);

        planService.choose(memberId, true);

        assertThat(goalTarget(yesterday)).isEqualByComparingTo(oldTarget);
        assertThat(goalTarget(today.get())).isEqualByComparingTo(openPlan().getTargetKcal());
        assertThat(goalTarget(today.get())).isNotEqualByComparingTo(oldTarget);
    }

    @Test
    void recalculateWithoutPending() {
        CoachingPlan before = openPlan();
        assertThat(before.isRecalcPending()).isFalse();

        planService.choose(memberId, true);

        assertThat(openPlan().getId()).isNotEqualTo(before.getId());
    }

    @Test
    void recalculateUsesLatestWeight() {
        weightRecordService.record(memberId, today.get(), new BigDecimal("55.0"));

        planService.choose(memberId, true);

        assertThat(openPlan().getCalcInput().weightKg()).isEqualByComparingTo("55.0");
    }

    @Test
    void dismissKeepsPlan() {
        dailyGoalService.get(memberId, today.get());
        CoachingPlan before = openPlan();
        BigDecimal todayTarget = goalTarget(today.get());
        changeGoalTo(HealthGoal.GAIN);

        planService.choose(memberId, false);
        planService.choose(memberId, false);

        CoachingPlan after = openPlan();
        assertThat(after.getId()).isEqualTo(before.getId());
        assertThat(after.isRecalcPending()).isFalse();
        assertThat(after.getTargetKcal()).isEqualByComparingTo(before.getTargetKcal());
        assertThat(goalTarget(today.get())).isEqualByComparingTo(todayTarget);
    }

    // 계산하는 사이 계획이 바뀌면 늦은 쪽은 409다(S15P31E101-499).
    // 두 요청이 같은 계획을 읽은 뒤에 쓰도록 계산에서 서로를 기다리게 한다. 그래서 실행 순서와 상관없이 늘 겹친다.
    @Test
    void concurrentRecalculate() {
        changeGoalTo(HealthGoal.GAIN);
        CyclicBarrier bothRead = new CyclicBarrier(2);
        doAnswer(
                        call -> {
                            bothRead.await(10, TimeUnit.SECONDS);
                            return held(call.getArgument(0));
                        })
                .when(adjuster)
                .adjust(any());
        Runnable recalculate = () -> planService.choose(memberId, true);
        Executor newThread = command -> new Thread(command).start();

        CompletableFuture<Void> first = CompletableFuture.runAsync(recalculate, newThread);
        CompletableFuture<Void> second = CompletableFuture.runAsync(recalculate, newThread);
        List<Throwable> failures =
                Stream.of(first, second)
                        .map(future -> future.handle((done, failure) -> failure).join())
                        .filter(Objects::nonNull)
                        .toList();

        // 먼저 쓴 쪽이 커밋한 뒤 잠그면 새 버전을 보고 409다. 잠금을 기다리다 깨어나면 H2는 닫힌 행만 다시 보고 열린 계획이 없다고 답한다.
        assertThat(failures)
                .hasSizeLessThanOrEqualTo(1)
                .extracting(Throwable::getCause)
                .allSatisfy(
                        cause ->
                                assertThat(cause)
                                        .isInstanceOfSatisfying(
                                                BusinessException.class,
                                                e ->
                                                        assertThat(e.getErrorCode())
                                                                .isEqualTo(ErrorCode.CONFLICT)));
        // 먼저 쓴 쪽이 연 버전만 열려 있고, 늦은 쪽은 닫힌 버전을 다시 열지 않는다
        assertThat(plans()).hasSize(2);
        assertThat(plans()).filteredOn(plan -> plan.getEndedOn() == null).hasSize(1);
    }

    @Test
    void currentPlanShowsPending() {
        changeGoalTo(HealthGoal.GAIN);
        assertThat(planService.current(memberId).isRecalcPending()).isTrue();

        planService.choose(memberId, false);
        assertThat(planService.current(memberId).isRecalcPending()).isFalse();

        // 계획이 없으면 지금 프로필로 만들어 돌려주고, 대기는 없다
        eraser.erase(memberId);
        CoachingPlan created = planService.current(memberId);
        assertThat(created.getCalcInput().healthGoal().name()).isEqualTo("GAIN");
        assertThat(created.isRecalcPending()).isFalse();
    }

    // 플랜 S15P31E101-321 T1~T3. 갱신 시각을 먼 과거로 돌려 둔 뒤 바뀌었는지 본다(시계 해상도와 무관하게 판정한다).
    @Test
    void judgeTouchesUpdatedAt() {
        DailyGoal goal = dailyGoalService.get(memberId, today.get());
        rewindUpdatedAt();

        judgeWriter.judge(goal.getId(), 0, today.now().toLocalDateTime());

        assertThat(goalUpdatedAt(today.get())).isAfter(LONG_AGO);
    }

    @Test
    void recalculateTouchesTodayGoalUpdatedAt() {
        LocalDate yesterday = today.get().minusDays(1);
        jdbcTemplate.update(
                "update program set started_on = ? where member_id = ?", yesterday, memberId);
        dailyGoalService.get(memberId, yesterday);
        dailyGoalService.get(memberId, today.get());
        changeGoalTo(HealthGoal.GAIN);
        rewindUpdatedAt();

        planService.choose(memberId, true);

        assertThat(goalUpdatedAt(today.get())).isAfter(LONG_AGO);
        assertThat(goalUpdatedAt(yesterday)).isEqualTo(LONG_AGO);
    }

    @Test
    void newGoalHasUpdatedAt() {
        DailyGoal goal = dailyGoalService.get(memberId, today.get());

        DailyGoal saved = dailyGoalRepository.findById(goal.getId()).orElseThrow();
        assertThat(saved.getUpdatedAt()).isAfterOrEqualTo(saved.getCreatedAt());
    }

    private void rewindUpdatedAt() {
        jdbcTemplate.update(
                "update daily_goal set updated_at = ? where member_id = ?", LONG_AGO, memberId);
    }

    private LocalDateTime goalUpdatedAt(LocalDate date) {
        return dailyGoalRepository
                .findByMemberIdAndGoalDate(memberId, date)
                .orElseThrow()
                .getUpdatedAt();
    }

    private void changeGoalTo(HealthGoal healthGoal) {
        memberProfileService.updateProfile(
                memberId,
                new ProfileUpdateCommand(
                        "꾸기친구",
                        healthGoal,
                        Gender.FEMALE,
                        LocalDate.of(1996, 3, 1),
                        new BigDecimal("160.0"),
                        ActivityLevel.MODERATE));
    }

    private CoachingPlan openPlan() {
        return planRepository.findByMemberIdAndEndedOnIsNull(memberId).orElseThrow();
    }

    private List<CoachingPlan> plans() {
        return planRepository.findAll().stream()
                .filter(plan -> plan.getMemberId().equals(memberId))
                .toList();
    }

    private BigDecimal goalTarget(LocalDate date) {
        return dailyGoalRepository
                .findByMemberIdAndGoalDate(memberId, date)
                .orElseThrow()
                .getTargetKcal();
    }
}

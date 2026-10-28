package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import com.ssafy.kkugi.domain.coaching.model.ActivityLevel;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import com.ssafy.kkugi.domain.coaching.model.DailyGoalRepository;
import com.ssafy.kkugi.domain.coaching.model.Gender;
import com.ssafy.kkugi.domain.coaching.model.HealthGoal;
import com.ssafy.kkugi.domain.coaching.model.PlanInput;
import com.ssafy.kkugi.domain.coaching.model.TargetCalculator;
import com.ssafy.kkugi.domain.growth.application.GrowthService;
import com.ssafy.kkugi.domain.growth.model.DailyJudgmentRepository;
import com.ssafy.kkugi.domain.growth.model.GrowthRecordRepository;
import com.ssafy.kkugi.domain.meal.application.MealQueryService;
import com.ssafy.kkugi.global.event.EventExecutorIdle;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

// 플랜 T11. 판정이 커밋되면 Growth 핸들러가 받아 하루 판정 기록과 식단 스트릭을 남긴다(ADR-0015).
// 테스트를 트랜잭션으로 감싸지 않아 커밋 뒤 핸들러가 돈다. 만든 행은 끝나고 지운다.
@SpringBootTest
class DailyGoalJudgmentGrowthTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 10, 22);
    private static final LocalDate YESTERDAY = TODAY.minusDays(1);
    private static final long MEMBER = 940_001L;

    @Autowired private DailyGoalJudgmentService service;
    @Autowired private ThreadPoolTaskExecutor eventExecutor;
    @Autowired private GrowthService growthService;
    @Autowired private CoachingPlanRepository planRepository;
    @Autowired private DailyGoalRepository goalRepository;
    @Autowired private GrowthRecordRepository growthRecordRepository;
    @Autowired private DailyJudgmentRepository dailyJudgmentRepository;

    @MockitoBean private MealQueryService mealQueryService;
    @MockitoBean private CoachingToday today;

    @BeforeEach
    void setUp() {
        given(today.get()).willReturn(TODAY);
        given(today.now())
                .willReturn(OffsetDateTime.of(2026, 10, 22, 0, 0, 0, 0, ZoneOffset.ofHours(9)));
        growthService.start(MEMBER, YESTERDAY);
        CoachingPlan plan =
                planRepository.saveAndFlush(
                        CoachingPlan.byFormula(
                                MEMBER,
                                new PlanInput(
                                        Gender.FEMALE,
                                        LocalDate.of(1996, 3, 1),
                                        new BigDecimal("160"),
                                        new BigDecimal("60"),
                                        HealthGoal.LOSE,
                                        ActivityLevel.MODERATE),
                                new TargetCalculator(),
                                YESTERDAY));
        given(mealQueryService.dailyIntakeKcal(MEMBER, YESTERDAY))
                .willReturn(plan.getTargetKcal().intValue());
    }

    @AfterEach
    void cleanUp() {
        dailyJudgmentRepository.findAll().stream()
                .filter(judgment -> judgment.getMemberId().equals(MEMBER))
                .forEach(dailyJudgmentRepository::delete);
        growthRecordRepository.findByMemberId(MEMBER).ifPresent(growthRecordRepository::delete);
        goalRepository
                .findByMemberIdAndGoalDate(MEMBER, YESTERDAY)
                .ifPresent(goalRepository::delete);
        planRepository.findByMemberIdAndEndedOnIsNull(MEMBER).ifPresent(planRepository::delete);
    }

    @Test
    void streakUpdated() {
        service.judgeUnjudgedDays();
        EventExecutorIdle.waitFor(eventExecutor);

        assertThat(dailyJudgmentRepository.existsByMemberIdAndGoalDate(MEMBER, YESTERDAY)).isTrue();
        assertThat(growthRecordRepository.findByMemberId(MEMBER))
                .get()
                .satisfies(record -> assertThat(record.getDietStreak().getCurrent()).isEqualTo(1));
    }
}

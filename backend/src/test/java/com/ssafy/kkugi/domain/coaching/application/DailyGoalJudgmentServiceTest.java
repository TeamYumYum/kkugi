package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;

import com.ssafy.kkugi.domain.coaching.event.DailyGoalJudged;
import com.ssafy.kkugi.domain.coaching.model.ActivityLevel;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import com.ssafy.kkugi.domain.coaching.model.DailyGoal;
import com.ssafy.kkugi.domain.coaching.model.DailyGoalRepository;
import com.ssafy.kkugi.domain.coaching.model.Gender;
import com.ssafy.kkugi.domain.coaching.model.HealthGoal;
import com.ssafy.kkugi.domain.coaching.model.PlanInput;
import com.ssafy.kkugi.domain.coaching.model.TargetCalculator;
import com.ssafy.kkugi.domain.meal.application.MealQueryService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.annotation.Transactional;

// 플랜 T4~T9. 열린 계획이 있는 회원마다 판정하지 않은 최근 7일을 판정하고, 한 번만 판정한다.
// 오늘은 10/22로 고정하고 Meal 섭취는 대역으로 정한다. 이벤트는 발행 횟수만 센다(Growth 반영은 DailyGoalJudgmentGrowthTest).
@SpringBootTest
@Transactional
@RecordApplicationEvents
class DailyGoalJudgmentServiceTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 10, 22);
    private static final LocalDate YESTERDAY = TODAY.minusDays(1);
    // 다른 테스트가 만든 회원과 겹치지 않는 큰 회원 ID
    private static final long MEMBER_A = 930_001L;
    private static final long MEMBER_B = 930_002L;

    @Autowired private DailyGoalJudgmentService service;
    @Autowired private CoachingPlanRepository planRepository;
    @Autowired private DailyGoalRepository goalRepository;
    @Autowired private ApplicationEvents events;

    @MockitoBean private MealQueryService mealQueryService;
    @MockitoBean private CoachingToday today;

    @BeforeEach
    void fixToday() {
        given(today.get()).willReturn(TODAY);
        given(today.now())
                .willReturn(OffsetDateTime.of(2026, 10, 22, 0, 0, 0, 0, ZoneOffset.ofHours(9)));
    }

    @Test
    void judgesYesterday() {
        savePlan(MEMBER_A, YESTERDAY);
        CoachingPlan plan = planRepository.findByMemberIdAndEndedOnIsNull(MEMBER_A).orElseThrow();
        given(mealQueryService.dailyIntakeKcal(MEMBER_A, YESTERDAY))
                .willReturn(plan.getTargetKcal().intValue());

        service.judgeUnjudgedDays();

        DailyGoal goal =
                goalRepository.findByMemberIdAndGoalDate(MEMBER_A, YESTERDAY).orElseThrow();
        assertThat(goal.getAchieved()).isTrue();
        assertThat(goal.getIntakeKcal()).isEqualTo(plan.getTargetKcal().intValue());
        assertThat(goal.getJudgedAt()).isEqualTo(TODAY.atStartOfDay());
        assertThat(judgedEvents(MEMBER_A))
                .containsExactly(new DailyGoalJudged(MEMBER_A, YESTERDAY, true));
    }

    @Test
    void catchesUpMissedDays() {
        savePlan(MEMBER_A, TODAY.minusDays(4));
        // 10/20은 이미 판정됨
        DailyGoal judged =
                goalRepository.saveAndFlush(
                        DailyGoal.of(
                                planRepository
                                        .findByMemberIdAndEndedOnIsNull(MEMBER_A)
                                        .orElseThrow(),
                                TODAY.minusDays(2),
                                TODAY));
        judged.judge(0, TODAY.minusDays(1).atStartOfDay());
        goalRepository.saveAndFlush(judged);

        service.judgeUnjudgedDays();

        // 10/20은 이미 판정되어 있었으므로 다시 판정하지 않고 이벤트도 나가지 않는다
        assertThat(judgedEvents(MEMBER_A))
                .extracting(DailyGoalJudged::goalDate)
                .containsExactly(TODAY.minusDays(4), TODAY.minusDays(3), TODAY.minusDays(1));
        assertThat(judgedDates(MEMBER_A))
                .containsExactly(
                        TODAY.minusDays(4),
                        TODAY.minusDays(3),
                        TODAY.minusDays(2),
                        TODAY.minusDays(1));
        assertThat(goalRepository.findByMemberIdAndGoalDate(MEMBER_A, TODAY.minusDays(2)))
                .get()
                .extracting(DailyGoal::getJudgedAt)
                .isEqualTo(TODAY.minusDays(1).atStartOfDay());
    }

    @Test
    void lookBackSevenDaysOnly() {
        savePlan(MEMBER_A, TODAY.minusDays(10));

        service.judgeUnjudgedDays();

        assertThat(judgedDates(MEMBER_A))
                .containsExactly(
                        TODAY.minusDays(7),
                        TODAY.minusDays(6),
                        TODAY.minusDays(5),
                        TODAY.minusDays(4),
                        TODAY.minusDays(3),
                        TODAY.minusDays(2),
                        TODAY.minusDays(1));
        assertThat(goalRepository.findByMemberIdAndGoalDate(MEMBER_A, TODAY.minusDays(8)))
                .isEmpty();
    }

    @Test
    void notBeforePlanStart() {
        savePlan(MEMBER_A, YESTERDAY);
        savePlan(MEMBER_B, TODAY);

        service.judgeUnjudgedDays();

        assertThat(judgedDates(MEMBER_A)).containsExactly(YESTERDAY);
        assertThat(goalRepository.findByMemberIdAndGoalDate(MEMBER_A, TODAY.minusDays(2)))
                .isEmpty();
        // 계획이 오늘 시작했으면 판정할 날이 없다
        assertThat(judgedDates(MEMBER_B)).isEmpty();
        assertThat(judgedEvents(MEMBER_B)).isEmpty();
    }

    @Test
    void oneFailureDoesNotStopOthers() {
        savePlan(MEMBER_A, YESTERDAY);
        savePlan(MEMBER_B, YESTERDAY);
        given(mealQueryService.dailyIntakeKcal(eq(MEMBER_A), any()))
                .willThrow(new IllegalStateException("meal down"));

        service.judgeUnjudgedDays();

        assertThat(goalRepository.findByMemberIdAndGoalDate(MEMBER_A, YESTERDAY))
                .get()
                .extracting(DailyGoal::isJudged)
                .isEqualTo(false);
        assertThat(judgedDates(MEMBER_B)).containsExactly(YESTERDAY);
    }

    @Test
    void runTwiceSameResult() {
        savePlan(MEMBER_A, YESTERDAY);
        given(mealQueryService.dailyIntakeKcal(anyLong(), any())).willReturn(0);

        service.judgeUnjudgedDays();
        service.judgeUnjudgedDays();

        assertThat(judgedDates(MEMBER_A)).containsExactly(YESTERDAY);
        assertThat(judgedEvents(MEMBER_A))
                .containsExactly(new DailyGoalJudged(MEMBER_A, YESTERDAY, false));
    }

    private void savePlan(long memberId, LocalDate startedOn) {
        planRepository.saveAndFlush(
                CoachingPlan.byFormula(
                        memberId,
                        new PlanInput(
                                Gender.FEMALE,
                                LocalDate.of(1996, 3, 1),
                                new BigDecimal("160"),
                                new BigDecimal("60"),
                                HealthGoal.LOSE,
                                ActivityLevel.MODERATE),
                        new TargetCalculator(),
                        startedOn));
    }

    private List<LocalDate> judgedDates(long memberId) {
        return goalRepository.findAll().stream()
                .filter(goal -> goal.getMemberId() == memberId && goal.isJudged())
                .map(DailyGoal::getGoalDate)
                .sorted()
                .toList();
    }

    private List<DailyGoalJudged> judgedEvents(long memberId) {
        return events.stream(DailyGoalJudged.class)
                .filter(event -> event.memberId() == memberId)
                .toList();
    }
}

package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.domain.coaching.model.ActivityLevel;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import com.ssafy.kkugi.domain.coaching.model.Gender;
import com.ssafy.kkugi.domain.coaching.model.HealthGoal;
import com.ssafy.kkugi.domain.coaching.model.PlanAdjustment;
import com.ssafy.kkugi.domain.coaching.model.PlanAdjustmentOutcome;
import com.ssafy.kkugi.domain.coaching.model.PlanAdjustmentRepository;
import com.ssafy.kkugi.domain.coaching.model.PlanInput;
import com.ssafy.kkugi.domain.coaching.model.TargetCalculator;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

// 플랜 S15P31E101-497 T11~T13. 저장소(H2, 엔티티 스키마)로 JSON 열과 주간 재조정 기록의 유일 키를 본다.
@SpringBootTest
class PlanAdjustmentPersistenceTest {

    private static final long A = 94_971L;
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 4);
    private static final LocalDate WEEK = LocalDate.of(2026, 11, 2);
    private static final PlanInput INPUT =
            new PlanInput(
                    Gender.FEMALE,
                    LocalDate.of(1996, 3, 1),
                    new BigDecimal("160"),
                    new BigDecimal("60"),
                    HealthGoal.LOSE,
                    ActivityLevel.MODERATE);

    @Autowired private CoachingPlanRepository plans;
    @Autowired private PlanAdjustmentRepository adjustments;
    @Autowired private JdbcTemplate jdbcTemplate;

    @AfterEach
    void cleanUp() {
        jdbcTemplate.update("delete from program where member_id = ?", A);
        jdbcTemplate.update("delete from plan_adjustment where member_id = ?", A);
    }

    @Test
    void roundTripsJsonColumns() {
        CoachingPlan saved =
                plans.saveAndFlush(CoachingPlan.byFormula(A, INPUT, new TargetCalculator(), TODAY));

        CoachingPlan read = plans.findById(saved.getId()).orElseThrow();

        assertThat(read.getEstimate()).isEqualTo(saved.getEstimate());
        assertThat(read.getBasis().recommendedKcal())
                .isEqualByComparingTo(saved.getBasis().recommendedKcal());
        assertThat(read.getBasis().goalCheckNeeded()).isFalse();
    }

    @Test
    void readsLegacyRowWithoutEstimate() {
        // 이 열이 생기기 전에 만든 버전은 두 열이 비어 있다
        CoachingPlan saved =
                plans.saveAndFlush(CoachingPlan.byFormula(A, INPUT, new TargetCalculator(), TODAY));
        jdbcTemplate.update(
                "update program set estimate = null, basis = null where id = ?", saved.getId());

        CoachingPlan read = plans.findById(saved.getId()).orElseThrow();

        assertThat(read.getEstimate()).isNull();
        assertThat(read.getBasis()).isNull();
        assertThat(read.getTargetKcal()).isEqualByComparingTo(saved.getTargetKcal());
    }

    @Test
    void rejectsSecondRowOfSameWeek() {
        adjustments.saveAndFlush(
                PlanAdjustment.of(A, WEEK, PlanAdjustmentOutcome.HELD, "NOT_ENOUGH_RECORDS", null));

        assertThatThrownBy(
                        () ->
                                adjustments.saveAndFlush(
                                        PlanAdjustment.of(
                                                A, WEEK, PlanAdjustmentOutcome.ADJUSTED, null, 1L)))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(adjustments.existsByMemberIdAndWeekStartDate(A, WEEK)).isTrue();
    }
}

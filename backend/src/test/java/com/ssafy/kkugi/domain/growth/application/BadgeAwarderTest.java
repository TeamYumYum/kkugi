package com.ssafy.kkugi.domain.growth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.ssafy.kkugi.domain.growth.model.Badge;
import com.ssafy.kkugi.domain.growth.model.BadgeRepository;
import com.ssafy.kkugi.domain.growth.model.GrowthMemberLockRepository;
import com.ssafy.kkugi.domain.growth.model.GrowthRecord;
import com.ssafy.kkugi.domain.growth.model.GrowthRecordRepository;
import com.ssafy.kkugi.domain.growth.model.MemberBadgeRepository;
import com.ssafy.kkugi.domain.meal.application.DailyNutritionView;
import com.ssafy.kkugi.domain.meal.application.MealQueryService;
import com.ssafy.kkugi.domain.workout.application.WorkoutRecordQueryService;
import com.ssafy.kkugi.domain.workout.model.PersonalRecordRepository;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/** 지급기가 새로 준 뱃지를 돌려주는지 본다. 플랜 S15P31E101-589 T1-T4. */
@SpringBootTest
class BadgeAwarderTest {
    private static final Long MEMBER = 454001L;
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 5);
    private static final LocalDateTime AWARDED_AT = TODAY.atTime(12, 30);

    @Autowired private BadgeAwarder awarder;
    @Autowired private BadgeRepository badges;
    @Autowired private GrowthRecordRepository growthRecords;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private PersonalRecordRepository personalRecords;
    @MockitoSpyBean private BadgeAwardStore store;
    @MockitoSpyBean private GrowthRecorder recorder;
    @MockitoSpyBean private GrowthMemberLocks memberLocks;
    @MockitoSpyBean private GrowthMemberLockRepository lockRepository;
    @MockitoSpyBean private MemberBadgeRepository earned;
    @MockitoBean private MealQueryService meals;
    @MockitoBean private WorkoutRecordQueryService workouts;
    @MockitoBean private GrowthToday today;
    @MockitoBean private GrowthAwardTime awardTime;

    @BeforeEach
    void prepare() {
        clean();
        jdbc.update(
                "INSERT INTO badge (code, name, description, category, condition_kind, threshold,"
                        + " created_at, updated_at) VALUES ('DIET_FIRST_RECORD', 'First meal', 'First"
                        + " meal', 'DIET', 'FIRST_RECORD', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP),"
                        + " ('WORKOUT_FIRST_RECORD', 'First workout', 'First workout', 'WORKOUT',"
                        + " 'FIRST_RECORD', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");
        given(today.get()).willReturn(TODAY);
        given(awardTime.now()).willReturn(AWARDED_AT);
    }

    @AfterEach
    void clean() {
        jdbc.update("DELETE FROM personal_record WHERE member_id = ?", MEMBER);
        jdbc.update("DELETE FROM member_badge WHERE member_id = ?", MEMBER);
        jdbc.update("DELETE FROM growth_record WHERE member_id = ?", MEMBER);
        jdbc.update("DELETE FROM growth_member_lock WHERE member_id = ?", MEMBER);
        jdbc.update("DELETE FROM member WHERE id = ?", MEMBER);
        jdbc.update(
                "DELETE FROM member_badge WHERE badge_id IN (SELECT id FROM badge WHERE"
                        + " condition_kind IN ('FIRST_RECORD', 'PR_COUNT'))");
        jdbc.update("DELETE FROM badge WHERE condition_kind IN ('FIRST_RECORD', 'PR_COUNT')");
    }

    @Test
    void awardsFirstMealBadgeWhenMealExists() {
        growthRecords.saveAndFlush(
                GrowthRecord.start(MEMBER, TODAY.minusYears(2), List.of(), List.of()));
        given(meals.dailyNutritionTotals(MEMBER, TODAY.minusDays(365), TODAY))
                .willReturn(List.of(day(TODAY.minusDays(365), 0), day(TODAY.minusDays(1), 1)));

        awarder.awardIfEligible(MEMBER);

        assertThat(earned.findAllByMemberIdOrderByIdAsc(MEMBER))
                .singleElement()
                .satisfies(
                        b -> {
                            assertThat(b.getBadge().getId()).isEqualTo(badge("DIET").getId());
                            assertThat(b.getEarnedAt()).isEqualTo(AWARDED_AT);
                            assertThat(b.getEvidenceStreakCount()).isZero();
                        });
        verify(workouts).list(MEMBER, TODAY.minusDays(365), TODAY);
        verify(memberLocks).create(MEMBER);
        verify(lockRepository).findForUpdateByMemberId(MEMBER);
    }

    @Test
    void doesNotAwardFirstMealBadgeWithoutMeal() {
        given(meals.dailyNutritionTotals(MEMBER, TODAY.minusDays(365), TODAY))
                .willReturn(List.of(day(TODAY, 0)));

        awarder.awardIfEligible(MEMBER);

        assertThat(earned.findAllByMemberIdOrderByIdAsc(MEMBER)).isEmpty();
        verify(meals).dailyNutritionTotals(MEMBER, TODAY.minusDays(365), TODAY);
        verify(recorder, never()).award(anyLong(), any(), any());
        verifyNoInteractions(memberLocks, lockRepository);
    }

    @Test
    void awardsFirstWorkoutBadgeWhenRecordExists() {
        LocalDate startedOn = TODAY.minusDays(10);
        growthRecords.saveAndFlush(GrowthRecord.start(MEMBER, startedOn, List.of(), List.of()));
        // 지급기는 반환된 기록의 존재만 보므로 다른 도메인의 모델을 만들지 않는다.
        given(workouts.list(MEMBER, startedOn, TODAY)).willReturn(Collections.singletonList(null));

        awarder.awardIfEligible(MEMBER);

        assertThat(earned.findAllByMemberIdOrderByIdAsc(MEMBER))
                .singleElement()
                .satisfies(
                        b -> assertThat(b.getBadge().getId()).isEqualTo(badge("WORKOUT").getId()));
    }

    @Test
    void isIdempotent() {
        Badge diet = badge("DIET");
        given(meals.dailyNutritionTotals(MEMBER, TODAY.minusDays(365), TODAY))
                .willReturn(List.of(day(TODAY, 1)));
        // 경합한 두 요청이 같은 미지급 목록을 읽은 상황을 재현해 실제 유일 제약도 확인한다.
        doReturn(List.of(diet)).when(store).pending(MEMBER);

        awarder.awardIfEligible(MEMBER);
        assertThatCode(() -> awarder.awardIfEligible(MEMBER)).doesNotThrowAnyException();

        assertThat(earned.findAllByMemberIdOrderByIdAsc(MEMBER)).hasSize(1);
        verify(store).exists(MEMBER, diet.getId());
    }

    @Test
    void keepsBadgeWhenRecordRemoved() {
        given(meals.dailyNutritionTotals(MEMBER, TODAY.minusDays(365), TODAY))
                .willReturn(List.of(day(TODAY, 1)));
        awarder.awardIfEligible(MEMBER);
        Long id = earned.findAllByMemberIdOrderByIdAsc(MEMBER).getFirst().getId();
        given(meals.dailyNutritionTotals(MEMBER, TODAY.minusDays(365), TODAY))
                .willReturn(List.of(day(TODAY, 0)));
        clearInvocations(meals);

        awarder.awardIfEligible(MEMBER);

        assertThat(earned.findAllByMemberIdOrderByIdAsc(MEMBER))
                .singleElement()
                .satisfies(
                        b -> {
                            assertThat(b.getId()).isEqualTo(id);
                            assertThat(b.getEarnedAt()).isEqualTo(AWARDED_AT);
                        });
        verifyNoInteractions(meals);
    }

    @Test
    void doesNotTakeLockWhenNothingToAward() {
        memberLocks.create(MEMBER);
        recorder.award(MEMBER, badge("DIET"), AWARDED_AT);
        recorder.award(MEMBER, badge("WORKOUT"), AWARDED_AT);
        clearInvocations(store, recorder, memberLocks, lockRepository, earned, today, awardTime);

        awarder.awardIfEligible(MEMBER);

        verifyNoInteractions(meals, workouts, today, awardTime);
        verifyNoInteractions(memberLocks, lockRepository, recorder);
        verify(earned, never()).saveAndFlush(any());
        verify(earned, never()).save(any());
    }

    @Test
    void doesNotAwardToWithdrawnMember() {
        jdbc.update(
                "INSERT INTO member (id, status, role, created_at, updated_at)"
                        + " VALUES (?, 'DEACTIVATED', 'USER', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                MEMBER);
        given(meals.dailyNutritionTotals(MEMBER, TODAY.minusDays(365), TODAY))
                .willReturn(List.of(day(TODAY, 1)));

        assertThatCode(() -> awarder.awardIfEligible(MEMBER)).doesNotThrowAnyException();

        assertThat(earned.findAllByMemberIdOrderByIdAsc(MEMBER)).isEmpty();
        assertThat(lockRepository.existsByMemberId(MEMBER)).isFalse();
        verify(earned, never()).saveAndFlush(any());
    }

    // T1
    @Test
    void 새로_준_식단_첫_기록_뱃지를_돌려준다() {
        growthRecords.saveAndFlush(
                GrowthRecord.start(MEMBER, TODAY.minusYears(2), List.of(), List.of()));
        given(meals.dailyNutritionTotals(MEMBER, TODAY.minusDays(365), TODAY))
                .willReturn(List.of(day(TODAY.minusDays(1), 1)));

        List<GrowthBadge> awarded = awarder.awardIfEligible(MEMBER);

        assertThat(awarded)
                .singleElement()
                .satisfies(
                        b -> {
                            assertThat(b.code()).isEqualTo("DIET_FIRST_RECORD");
                            assertThat(b.name()).isEqualTo("First meal");
                            assertThat(b.description()).isEqualTo("First meal");
                            assertThat(b.category()).isEqualTo("DIET");
                            assertThat(b.conditionKind()).isEqualTo("FIRST_RECORD");
                            assertThat(b.threshold()).isEqualTo(1);
                            assertThat(b.earnedAt())
                                    .isEqualTo(AWARDED_AT.atOffset(ZoneOffset.ofHours(9)));
                        });
    }

    // T2
    @Test
    void 이미_받은_회원에게는_빈_목록을_돌려준다() {
        given(meals.dailyNutritionTotals(MEMBER, TODAY.minusDays(365), TODAY))
                .willReturn(List.of(day(TODAY, 1)));
        assertThat(awarder.awardIfEligible(MEMBER)).hasSize(1);

        assertThat(awarder.awardIfEligible(MEMBER)).isEmpty();
        assertThat(earned.findAllByMemberIdOrderByIdAsc(MEMBER)).hasSize(1);
    }

    // T3
    @Test
    void 조건을_못_채우면_빈_목록을_돌려주고_획득_사실도_남기지_않는다() {
        given(meals.dailyNutritionTotals(MEMBER, TODAY.minusDays(365), TODAY))
                .willReturn(List.of(day(TODAY, 0)));

        assertThat(awarder.awardIfEligible(MEMBER)).isEmpty();
        assertThat(earned.findAllByMemberIdOrderByIdAsc(MEMBER)).isEmpty();
    }

    // T4
    @Test
    void 남이_먼저_준_뱃지는_새로_받은_목록에_넣지_않는다() {
        Badge diet = badge("DIET");
        given(meals.dailyNutritionTotals(MEMBER, TODAY.minusDays(365), TODAY))
                .willReturn(List.of(day(TODAY, 1)));
        // 경합한 두 요청이 같은 미지급 목록을 읽은 상황을 재현한다. 두 번째 호출이 유일 제약에 걸린다.
        doReturn(List.of(diet)).when(store).pending(MEMBER);
        assertThat(awarder.awardIfEligible(MEMBER)).hasSize(1);

        List<GrowthBadge> second = awarder.awardIfEligible(MEMBER);

        assertThat(second).isEmpty();
        assertThat(earned.findAllByMemberIdOrderByIdAsc(MEMBER)).hasSize(1);
        verify(store).exists(MEMBER, diet.getId());
    }

    @Test
    void PR_횟수가_임계값에_이르면_지급한다() {
        seedPrBadges();
        given(workouts.personalRecordCount(MEMBER)).willReturn(5L);

        assertThat(awarder.awardIfEligible(MEMBER))
                .extracting(GrowthBadge::name)
                .containsExactlyInAnyOrder("첫 PR", "PR 5회");
        assertThat(earned.findAllByMemberIdOrderByIdAsc(MEMBER))
                .hasSize(2)
                .allSatisfy(
                        b -> {
                            assertThat(b.getEarnedAt()).isEqualTo(AWARDED_AT);
                            assertThat(b.getEvidenceStreakCount()).isZero();
                        });
        verify(workouts).personalRecordCount(MEMBER);
    }

    @Test
    void PR_횟수가_모자라면_지급하지_않는다() {
        seedPrBadges();
        given(workouts.personalRecordCount(MEMBER)).willReturn(0L);

        assertThat(awarder.awardIfEligible(MEMBER)).isEmpty();
        assertThat(earned.findAllByMemberIdOrderByIdAsc(MEMBER)).isEmpty();
        verify(workouts).personalRecordCount(MEMBER);
    }

    @Test
    void 이미_받은_PR_뱃지는_다시_주지_않는다() {
        seedPrBadges();
        given(workouts.personalRecordCount(MEMBER)).willReturn(1L);
        assertThat(awarder.awardIfEligible(MEMBER))
                .extracting(GrowthBadge::name)
                .containsExactly("첫 PR");
        given(workouts.personalRecordCount(MEMBER)).willReturn(5L);
        clearInvocations(workouts);

        assertThat(awarder.awardIfEligible(MEMBER))
                .extracting(GrowthBadge::name)
                .containsExactly("PR 5회");
        assertThat(earned.findAllByMemberIdOrderByIdAsc(MEMBER)).hasSize(2);
        verify(workouts).personalRecordCount(MEMBER);
    }

    @Test
    void 기준선만_있는_회원은_PR_뱃지를_받지_않는다() {
        seedPrBadges();
        jdbc.update(
                "INSERT INTO personal_record (member_id, exercise_id, reps, weight_kg, kind,"
                        + " session_id, achieved_at, created_at) VALUES (?, 1, 5, 50, 'BASELINE', 1,"
                        + " CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                MEMBER);
        WorkoutRecordQueryService query =
                new WorkoutRecordQueryService(null, personalRecords, null);
        given(workouts.personalRecordCount(MEMBER))
                .willAnswer(invocation -> query.personalRecordCount(MEMBER));

        assertThat(query.personalRecordCount(MEMBER)).isZero();
        assertThat(awarder.awardIfEligible(MEMBER)).isEmpty();
        assertThat(earned.findAllByMemberIdOrderByIdAsc(MEMBER)).isEmpty();
        verify(workouts).personalRecordCount(MEMBER);
    }

    @Test
    void PR_뱃지가_모두_지급됐으면_횟수를_읽지_않는다() {
        seedPrBadges();
        given(workouts.personalRecordCount(MEMBER)).willReturn(50L);
        assertThat(awarder.awardIfEligible(MEMBER)).hasSize(4);
        clearInvocations(workouts);

        assertThat(awarder.awardIfEligible(MEMBER)).isEmpty();
        verify(workouts, never()).personalRecordCount(MEMBER);
        assertThat(earned.findAllByMemberIdOrderByIdAsc(MEMBER)).hasSize(4);
    }

    @Test
    void 유일_제약_경합은_새로_받은_목록에_넣지_않는다() {
        seedPrBadges();
        Badge first =
                badges.findAllByCategoryAndConditionKindOrderByThresholdAsc("WORKOUT", "PR_COUNT")
                        .getFirst();
        doReturn(List.of(first)).when(store).pendingByConditionKind(MEMBER, "PR_COUNT");
        given(workouts.personalRecordCount(MEMBER)).willReturn(1L);
        assertThat(awarder.awardIfEligible(MEMBER)).hasSize(1);

        assertThat(awarder.awardIfEligible(MEMBER)).isEmpty();
        assertThat(earned.findAllByMemberIdOrderByIdAsc(MEMBER)).hasSize(1);
        verify(store).exists(MEMBER, first.getId());
    }

    private void seedPrBadges() {
        for (int threshold : List.of(1, 5, 20, 50)) {
            String name = threshold == 1 ? "첫 PR" : "PR " + threshold + "회";
            jdbc.update(
                    "INSERT INTO badge (code, name, description, category, condition_kind,"
                            + " threshold, created_at, updated_at) VALUES (?, ?, ?, 'WORKOUT', 'PR_COUNT',"
                            + " ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                    "WORKOUT_PR_" + threshold,
                    name,
                    name,
                    threshold);
        }
    }

    private Badge badge(String category) {
        return badges.findAllByCategoryAndConditionKindOrderByThresholdAsc(category, "FIRST_RECORD")
                .getFirst();
    }

    private static DailyNutritionView day(LocalDate date, int count) {
        return new DailyNutritionView(
                date, count, 0, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
    }
}

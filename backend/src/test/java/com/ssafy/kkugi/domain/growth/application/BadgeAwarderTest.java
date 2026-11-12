package com.ssafy.kkugi.domain.growth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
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
                        + " condition_kind IN ('FIRST_RECORD', 'PR_COUNT', 'VOLUME_KG', 'PROTEIN_G'))");
        jdbc.update(
                "DELETE FROM badge WHERE condition_kind IN ('FIRST_RECORD', 'PR_COUNT', 'VOLUME_KG', 'PROTEIN_G')");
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
    void PR_뱃지를_더는_지급하지_않는다() {
        // PR 뱃지 정의가 남아 있고 조건을 넘치게 채워도 지급하지 않는다.
        // 운영 DB에서 마이그레이션이 지우기 전의 상태를 흉내 낸다.
        // PR 횟수를 넉넉히 두고 운동 기록도 둬야, PR을 일반 WORKOUT 조건으로 잘못 주는 회귀까지 잡힌다(리뷰 R1 F3 · R2 F3)
        seedPrBadges();
        given(workouts.personalRecordCount(MEMBER)).willReturn(50L);
        // 지급기는 반환된 기록의 존재만 보므로 다른 도메인의 모델을 만들지 않는다
        given(workouts.list(eq(MEMBER), any(), any())).willReturn(Collections.singletonList(null));

        // 운동 첫 기록 뱃지는 받지만 PR 뱃지는 하나도 받지 않는다
        assertThat(awarder.awardIfEligible(MEMBER))
                .extracting(GrowthBadge::conditionKind)
                .containsOnly("FIRST_RECORD");
        // 저장된 획득은 운동 첫 기록 하나뿐이고 PR 뱃지 ID를 가리키지 않는다
        assertThat(earned.findAllByMemberIdOrderByIdAsc(MEMBER))
                .singleElement()
                .satisfies(
                        b -> assertThat(b.getBadge().getId()).isEqualTo(badge("WORKOUT").getId()));
    }

    @Test
    void PR_횟수를_읽지_않는다() {
        seedPrBadges();

        awarder.awardIfEligible(MEMBER);

        verify(workouts, never()).personalRecordCount(MEMBER);
    }

    @Test
    void 누적_볼륨이_임계값에_이르면_지급한다() {
        seedCumulativeBadges();
        given(workouts.totalVolumeKg(MEMBER)).willReturn(5000L);
        given(meals.totalProteinG(MEMBER)).willReturn(BigDecimal.ZERO);

        assertThat(awarder.awardIfEligible(MEMBER))
                .extracting(GrowthBadge::name)
                .containsExactlyInAnyOrder("기린 한 마리", "코끼리 한 마리");
        verify(workouts).totalVolumeKg(MEMBER);
    }

    @Test
    void 누적_볼륨이_모자라면_지급하지_않는다() {
        seedCumulativeBadges();
        given(workouts.totalVolumeKg(MEMBER)).willReturn(900L);
        given(meals.totalProteinG(MEMBER)).willReturn(BigDecimal.ZERO);

        assertThat(awarder.awardIfEligible(MEMBER)).isEmpty();
        assertThat(earned.findAllByMemberIdOrderByIdAsc(MEMBER)).isEmpty();
    }

    @Test
    void 누적_단백질이_임계값에_이르면_지급한다() {
        seedCumulativeBadges();
        given(meals.totalProteinG(MEMBER)).willReturn(new BigDecimal("3000"));

        assertThat(awarder.awardIfEligible(MEMBER))
                .extracting(GrowthBadge::name)
                .containsExactlyInAnyOrder("첫 닭가슴살", "닭가슴살 러버");
        verify(meals).totalProteinG(MEMBER);
    }

    @Test
    void 누적_단백질이_모자라면_지급하지_않는다() {
        seedCumulativeBadges();
        given(meals.totalProteinG(MEMBER)).willReturn(new BigDecimal("400"));

        assertThat(awarder.awardIfEligible(MEMBER)).isEmpty();
        assertThat(earned.findAllByMemberIdOrderByIdAsc(MEMBER)).isEmpty();
    }

    @Test
    void 이미_받은_누적_뱃지는_다시_주지_않는다() {
        seedCumulativeBadges();
        given(meals.totalProteinG(MEMBER)).willReturn(BigDecimal.ZERO);
        given(workouts.totalVolumeKg(MEMBER)).willReturn(1000L);
        assertThat(awarder.awardIfEligible(MEMBER))
                .extracting(GrowthBadge::name)
                .containsExactly("기린 한 마리");
        given(workouts.totalVolumeKg(MEMBER)).willReturn(5000L);

        assertThat(awarder.awardIfEligible(MEMBER))
                .extracting(GrowthBadge::name)
                .containsExactly("코끼리 한 마리");
        assertThat(earned.findAllByMemberIdOrderByIdAsc(MEMBER)).hasSize(2);
    }

    @Test
    void 볼륨_뱃지가_모두_지급됐으면_볼륨_합계를_읽지_않는다() {
        seedCumulativeBadges();
        given(meals.totalProteinG(MEMBER)).willReturn(BigDecimal.ZERO);
        given(workouts.totalVolumeKg(MEMBER)).willReturn(500000L);
        assertThat(awarder.awardIfEligible(MEMBER)).hasSize(4);
        clearInvocations(workouts, meals);
        given(meals.totalProteinG(MEMBER)).willReturn(new BigDecimal("3000"));

        assertThat(awarder.awardIfEligible(MEMBER)).hasSize(2);
        verify(workouts, never()).totalVolumeKg(MEMBER);
        verify(meals).totalProteinG(MEMBER);
    }

    @Test
    void 단백질_뱃지가_모두_지급됐으면_단백질_합계를_읽지_않는다() {
        seedCumulativeBadges();
        given(meals.totalProteinG(MEMBER)).willReturn(new BigDecimal("50000"));
        assertThat(awarder.awardIfEligible(MEMBER)).hasSize(4);
        clearInvocations(workouts, meals);
        given(workouts.totalVolumeKg(MEMBER)).willReturn(5000L);

        assertThat(awarder.awardIfEligible(MEMBER)).hasSize(2);
        verify(meals, never()).totalProteinG(MEMBER);
        verify(workouts).totalVolumeKg(MEMBER);
    }

    @Test
    void 누적_뱃지의_유일_제약_경합도_새로_받은_목록에_넣지_않는다() {
        seedCumulativeBadges();
        Badge first =
                badges.findAllByCategoryAndConditionKindOrderByThresholdAsc("WORKOUT", "VOLUME_KG")
                        .getFirst();
        doReturn(List.of(first)).when(store).pendingByConditionKind(MEMBER, "VOLUME_KG");
        given(workouts.totalVolumeKg(MEMBER)).willReturn(1000L);
        given(meals.totalProteinG(MEMBER)).willReturn(BigDecimal.ZERO);
        assertThat(awarder.awardIfEligible(MEMBER)).hasSize(1);

        assertThat(awarder.awardIfEligible(MEMBER)).isEmpty();
        verify(store).exists(MEMBER, first.getId());
        assertThat(earned.findAllByMemberIdOrderByIdAsc(MEMBER)).hasSize(1);
    }

    private void seedCumulativeBadges() {
        seedCumulativeKind(
                "WORKOUT",
                "VOLUME_KG",
                new int[] {1000, 5000, 50000, 500000},
                List.of("기린 한 마리", "코끼리 한 마리", "비행기 한 대", "빌딩 한 채"));
        seedCumulativeKind(
                "DIET",
                "PROTEIN_G",
                new int[] {500, 3000, 15000, 50000},
                List.of("첫 닭가슴살", "닭가슴살 러버", "닭가슴살 장인", "닭가슴살 농장주"));
    }

    private void seedCumulativeKind(
            String category, String kind, int[] thresholds, List<String> names) {
        for (int i = 0; i < thresholds.length; i++) {
            String prefix = kind.equals("VOLUME_KG") ? "WORKOUT_VOLUME_" : "DIET_PROTEIN_";
            jdbc.update(
                    "INSERT INTO badge (code, name, description, category, condition_kind, threshold, created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                    prefix + thresholds[i],
                    names.get(i),
                    names.get(i),
                    category,
                    kind,
                    thresholds[i]);
        }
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

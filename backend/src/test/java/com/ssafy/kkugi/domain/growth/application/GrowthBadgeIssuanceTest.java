package com.ssafy.kkugi.domain.growth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import com.ssafy.kkugi.domain.growth.model.MemberBadge;
import com.ssafy.kkugi.domain.growth.model.WeeklyJudgment;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

class GrowthBadgeIssuanceTest extends GrowthIntegrationTestSupport {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 10, 29, 23, 59, 59, 123456000);

    /** 2026-09-28은 월요일이다. 주간 판정은 그 주의 월요일 날짜로 가리킨다. */
    private static final LocalDate FIRST_MONDAY = LocalDate.of(2026, 9, 28);

    @MockitoBean GrowthAwardTime awardTime;
    @Autowired JdbcTemplate jdbc;

    List<MemberBadge> earned() {
        return memberBadgeRepository.findAllByMemberIdOrderByIdAsc(1L);
    }

    /** 획득한 뱃지의 종류 코드를 지급순으로 읽는다. 정의를 지연 로딩으로 따라가면 트랜잭션 밖이라 초기화할 수 없으므로 SQL로 합쳐 읽는다. */
    List<String> earnedCodes() {
        return jdbc.queryForList(
                "select b.code from member_badge mb join badge b on b.id = mb.badge_id"
                        + " where mb.member_id = 1 order by mb.id",
                String.class);
    }

    private static LocalDate monday(int weeksFromFirst) {
        return FIRST_MONDAY.plusWeeks(weeksFromFirst);
    }

    // T3 (S15P31E101-298)
    @Test
    void thirdDailyAchievement() {
        given(awardTime.now()).willReturn(NOW);
        startWithDiet(1L, 1, 2, 3);
        assertThat(dietDays(1L)).isEqualTo(3);
        assertThat(dietLongest(1L)).isEqualTo(3);
        assertThat(earned())
                .singleElement()
                .satisfies(
                        b -> {
                            assertThat(b.getEvidenceStreakCount()).isEqualTo(3);
                            assertThat(b.getEarnedAt()).isEqualTo(NOW);
                        });
    }

    // T4 (S15P31E101-298)
    @Test
    void lateResultUnlocksNext() {
        given(awardTime.now()).willReturn(NOW);
        startWithDiet(1L, 1, 2, 3, 5, 6, 7);
        var original = earned().getFirst();
        given(awardTime.now()).willReturn(NOW.plusDays(1));
        service.applyDailyResult(1L, d(10, 4), true);
        assertThat(dietLongest(1L)).isEqualTo(7);
        assertThat(earned()).hasSize(2);
        assertThat(earned().getFirst().getEarnedAt()).isEqualTo(original.getEarnedAt());
        assertThat(earned().getLast().getEarnedAt()).isEqualTo(NOW.plusDays(1));
    }

    // T5, T6 (S15P31E101-298)
    @Test
    void sameResultAndReachievement() {
        given(awardTime.now()).willReturn(NOW);
        startWithDiet(1L, 1, 2, 3, 4, 5, 6, 7);
        var ids = earned().stream().map(MemberBadge::getId).toList();
        service.applyDailyResult(1L, d(10, 7), false);
        service.applyDailyResult(1L, d(10, 8), false);
        assertThat(dietDays(1L)).isZero();
        assertThat(dietLongest(1L)).isEqualTo(7);
        assertThat(earned()).hasSize(2).allSatisfy(b -> assertThat(b.getEarnedAt()).isEqualTo(NOW));
        given(awardTime.now()).willReturn(NOW.plusDays(1));
        for (int i = 9; i <= 15; i++) service.applyDailyResult(1L, d(10, i), true);
        assertThat(earned().stream().map(MemberBadge::getId).toList()).isEqualTo(ids);
        assertThat(earned()).allSatisfy(b -> assertThat(b.getEarnedAt()).isEqualTo(NOW));
    }

    // T7 (S15P31E101-298)
    @Test
    void pendingBeforeStart() {
        given(awardTime.now()).willReturn(NOW);
        for (int i = 1; i <= 7; i++) service.applyDailyResult(1L, d(10, i), true);
        assertThat(earned()).isEmpty();
        service.start(1L, d(10, 29));
        assertThat(earned()).hasSize(2).allSatisfy(b -> assertThat(b.getEarnedAt()).isEqualTo(NOW));
        service.start(1L, d(10, 30));
        assertThat(earned()).hasSize(2);
    }

    // T8 (S15P31E101-298). 운동 달성은 식단 뱃지를 주지 않는다. 운동 뱃지는 S15P31E101-451 T2가 본다
    @Test
    void workoutDoesNotIssueDiet() {
        given(awardTime.now()).willReturn(NOW);
        service.start(1L, d(10, 1));
        service.applyWeeklyResult(1L, d(10, 5), true);
        service.applyWeeklyResult(1L, d(10, 12), false);
        service.recoverWeeklyResult(1L, d(10, 12));
        assertThat(growth(1L).getWorkoutStreak().getCurrent()).isEqualTo(2);
        assertThat(earnedCodes()).containsExactly("WORKOUT_STREAK_1_WEEKS");
    }

    // T15 (S15P31E101-298)
    @Test
    void koreanTimeAndExistingTimestamp() {
        var time =
                new GrowthAwardTime(
                        Clock.fixed(
                                Instant.parse("2026-10-29T15:00:00.123456789Z"), ZoneOffset.UTC));
        assertThat(time.now()).isEqualTo(LocalDateTime.of(2026, 10, 30, 0, 0, 0, 123456000));
        given(awardTime.now()).willReturn(time.now());
        for (int i = 1; i <= 7; i++) service.applyDailyResult(1L, d(10, i), true);
        service.start(1L, d(10, 30));
        given(awardTime.now()).willReturn(time.now().plusDays(1));
        service.applyDailyResult(1L, d(10, 8), true);
        assertThat(earned())
                .hasSize(2)
                .allSatisfy(b -> assertThat(b.getEarnedAt()).isEqualTo(time.now()));
    }

    // T2 (S15P31E101-451)
    @Test
    void firstWeeklyAchievementIssuesOneWeek() {
        given(awardTime.now()).willReturn(NOW);
        service.start(1L, FIRST_MONDAY);

        service.applyWeeklyResult(1L, monday(1), true);

        assertThat(growth(1L).getWorkoutStreak().getLongest()).isEqualTo(1);
        assertThat(earnedCodes()).containsExactly("WORKOUT_STREAK_1_WEEKS");
        assertThat(earned())
                .singleElement()
                .satisfies(
                        b -> {
                            assertThat(b.getEvidenceStreakCount()).isEqualTo(1);
                            assertThat(b.getEarnedAt()).isEqualTo(NOW);
                        });
    }

    /**
     * T3 (S15P31E101-451). 운동 뱃지가 없던 때의 주간 판정 11주가 이미 보관되어 있고, 열두 번째 주의 판정이 처음으로 지급 규칙을 거친다. 최장이
     * 0에서 12로 한 번에 늘어 미지급 단계를 모두 받는다(B3).
     */
    @Test
    void weeklyJumpIssuesAllUnearnedSteps() {
        given(awardTime.now()).willReturn(NOW);
        service.start(1L, FIRST_MONDAY);
        for (int week = 0; week < 11; week++) {
            weeklyJudgmentRepository.saveAndFlush(WeeklyJudgment.record(1L, monday(week), true));
        }
        assertThat(growth(1L).getWorkoutStreak().getLongest()).isZero();
        assertThat(earned()).isEmpty();

        service.applyWeeklyResult(1L, monday(11), true);

        assertThat(growth(1L).getWorkoutStreak().getLongest()).isEqualTo(12);
        assertThat(earnedCodes())
                .containsExactly(
                        "WORKOUT_STREAK_1_WEEKS",
                        "WORKOUT_STREAK_4_WEEKS",
                        "WORKOUT_STREAK_12_WEEKS");
        assertThat(earned()).allSatisfy(b -> assertThat(b.getEarnedAt()).isEqualTo(NOW));
    }

    // T4 (S15P31E101-451)
    @Test
    void sameWorkoutBadgeIssuedOnce() {
        given(awardTime.now()).willReturn(NOW);
        service.start(1L, FIRST_MONDAY);
        service.applyWeeklyResult(1L, monday(1), true);
        var ids = earned().stream().map(MemberBadge::getId).toList();
        given(awardTime.now()).willReturn(NOW.plusDays(1));

        service.applyWeeklyResult(1L, monday(1), true);
        service.recoverWeeklyResult(1L, monday(1));

        assertThat(earned().stream().map(MemberBadge::getId).toList()).isEqualTo(ids);
        assertThat(earned()).allSatisfy(b -> assertThat(b.getEarnedAt()).isEqualTo(NOW));
    }

    // T5 (S15P31E101-451)
    @Test
    void brokenWorkoutStreakKeepsBadges() {
        given(awardTime.now()).willReturn(NOW);
        service.start(1L, FIRST_MONDAY);
        service.applyWeeklyResult(1L, monday(1), true);

        service.applyWeeklyResult(1L, monday(2), false);

        assertThat(growth(1L).getWorkoutStreak().getCurrent()).isZero();
        assertThat(growth(1L).getWorkoutStreak().getLongest()).isEqualTo(1);
        assertThat(earnedCodes()).containsExactly("WORKOUT_STREAK_1_WEEKS");
        assertThat(earned()).allSatisfy(b -> assertThat(b.getEarnedAt()).isEqualTo(NOW));
    }

    // T6 (S15P31E101-451)
    @Test
    void recoveredWeekIssuesWorkoutBadge() {
        given(awardTime.now()).willReturn(NOW);
        service.start(1L, FIRST_MONDAY);
        service.applyWeeklyResult(1L, monday(1), false);
        assertThat(earned()).isEmpty();

        service.recoverWeeklyResult(1L, monday(1));

        assertThat(growth(1L).getWorkoutStreak().getLongest()).isEqualTo(1);
        assertThat(earnedCodes()).containsExactly("WORKOUT_STREAK_1_WEEKS");
        assertThat(earned())
                .singleElement()
                .satisfies(b -> assertThat(b.getEvidenceStreakCount()).isEqualTo(1));
    }

    // T7 (S15P31E101-451)
    @Test
    void startIssuesBothKinds() {
        given(awardTime.now()).willReturn(NOW);
        for (int day = 1; day <= 3; day++) service.applyDailyResult(1L, d(10, day), true);
        service.applyWeeklyResult(1L, monday(1), true);
        assertThat(earned()).isEmpty();

        service.start(1L, d(10, 29));

        assertThat(earnedCodes())
                .containsExactlyInAnyOrder("DIET_STREAK_3_DAYS", "WORKOUT_STREAK_1_WEEKS");
        assertThat(earned()).allSatisfy(b -> assertThat(b.getEarnedAt()).isEqualTo(NOW));
    }

    // T8 (S15P31E101-451)
    @Test
    void dietDoesNotIssueWorkout() {
        given(awardTime.now()).willReturn(NOW);

        startWithDiet(1L, 1, 2, 3);

        assertThat(growth(1L).getWorkoutStreak().getLongest()).isZero();
        assertThat(earnedCodes()).containsExactly("DIET_STREAK_3_DAYS");
    }
}

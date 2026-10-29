package com.ssafy.kkugi.domain.growth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import com.ssafy.kkugi.domain.growth.model.MemberBadge;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

class GrowthBadgeIssuanceTest extends GrowthIntegrationTestSupport {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 10, 29, 23, 59, 59, 123456000);
    @MockitoBean GrowthAwardTime awardTime;

    List<MemberBadge> earned() {
        return memberBadgeRepository.findAllByMemberIdOrderByIdAsc(1L);
    }

    // T3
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
                            assertThat(b.getEvidenceStreakDays()).isEqualTo(3);
                            assertThat(b.getEarnedAt()).isEqualTo(NOW);
                        });
    }

    // T4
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

    // T5, T6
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

    // T7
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

    // T8
    @Test
    void workoutDoesNotIssueDiet() {
        given(awardTime.now()).willReturn(NOW);
        service.start(1L, d(10, 1));
        service.applyWeeklyResult(1L, d(10, 5), true);
        service.applyWeeklyResult(1L, d(10, 12), false);
        service.recoverWeeklyResult(1L, d(10, 12));
        assertThat(growth(1L).getWorkoutStreak().getCurrent()).isEqualTo(2);
        assertThat(earned()).isEmpty();
    }

    // T15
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
}

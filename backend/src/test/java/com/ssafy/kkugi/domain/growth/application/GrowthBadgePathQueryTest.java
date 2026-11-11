package com.ssafy.kkugi.domain.growth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.BDDMockito.given;

import com.ssafy.kkugi.domain.growth.model.Badge;
import com.ssafy.kkugi.domain.growth.model.BadgeRepository;
import com.ssafy.kkugi.domain.growth.model.BadgeStreakKind;
import com.ssafy.kkugi.domain.growth.model.DailyJudgment;
import com.ssafy.kkugi.domain.growth.model.DailyJudgmentRepository;
import com.ssafy.kkugi.domain.growth.model.GrowthRecord;
import com.ssafy.kkugi.domain.growth.model.GrowthRecordRepository;
import com.ssafy.kkugi.domain.growth.model.MemberBadge;
import com.ssafy.kkugi.domain.growth.model.MemberBadgeRepository;
import com.ssafy.kkugi.domain.growth.model.StreakEntry;
import com.ssafy.kkugi.domain.growth.model.WeeklyJudgment;
import com.ssafy.kkugi.domain.growth.model.WeeklyJudgmentRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import org.hibernate.SessionFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
@Sql("/growth/badge-definitions.sql")
class GrowthBadgePathQueryTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 10, 29);
    private static final LocalDateTime EARNED = LocalDateTime.of(2026, 10, 28, 0, 5, 0);
    @Autowired private GrowthQueryService queries;
    @Autowired private GrowthRecordRepository growth;
    @Autowired private DailyJudgmentRepository daily;
    @Autowired private WeeklyJudgmentRepository weekly;
    @Autowired private MemberBadgeRepository earned;
    @Autowired private BadgeRepository definitions;
    @Autowired private EntityManager entityManager;
    @Autowired private EntityManagerFactory entityManagerFactory;
    @MockitoBean private GrowthToday today;

    @BeforeEach
    void prepare() {
        earned.deleteAllInBatch();
        daily.deleteAllInBatch();
        weekly.deleteAllInBatch();
        growth.deleteAllInBatch();
        given(today.get()).willReturn(TODAY);
    }

    @Test
    void savedAwardsOnlyAndReadDoesNotFillMissingMilestones() {
        var hundredDays =
                TODAY.minusDays(100)
                        .datesUntil(TODAY)
                        .map(date -> new StreakEntry(date, true))
                        .toList();
        growth.saveAndFlush(GrowthRecord.start(1L, TODAY.minusDays(120), hundredDays, List.of()));
        earned.saveAndFlush(MemberBadge.awardStreak(1L, badge(3), BadgeStreakKind.DIET, 3, EARNED));

        var result = queries.summary(1L);
        var again = queries.summary(1L);

        assertThat(result.diet().getLongest()).isEqualTo(100);
        assertThat(result.badges())
                .extracting(GrowthBadge::code)
                .containsExactly(
                        "DIET_STREAK_3_DAYS",
                        "DIET_STREAK_7_DAYS",
                        "DIET_STREAK_30_DAYS",
                        "DIET_STREAK_100_DAYS",
                        "WORKOUT_STREAK_1_WEEKS",
                        "WORKOUT_STREAK_4_WEEKS",
                        "WORKOUT_STREAK_12_WEEKS",
                        "WORKOUT_STREAK_26_WEEKS");
        assertThat(result.badges())
                .extracting(GrowthBadge::category, GrowthBadge::conditionKind)
                .containsExactly(
                        tuple("DIET", "STREAK_DAYS"),
                        tuple("DIET", "STREAK_DAYS"),
                        tuple("DIET", "STREAK_DAYS"),
                        tuple("DIET", "STREAK_DAYS"),
                        tuple("WORKOUT", "STREAK_WEEKS"),
                        tuple("WORKOUT", "STREAK_WEEKS"),
                        tuple("WORKOUT", "STREAK_WEEKS"),
                        tuple("WORKOUT", "STREAK_WEEKS"));
        assertThat(result.badges())
                .extracting(GrowthBadge::threshold)
                .containsExactly(3, 7, 30, 100, 1, 4, 12, 26);
        assertThat(result.badges().stream().filter(b -> b.earnedAt() != null)).hasSize(1);
        assertThat(result.badges().getFirst().earnedAt().getOffset())
                .isEqualTo(ZoneOffset.ofHours(9));
        assertThat(result.badges().getFirst().earnedAt().toInstant())
                .isEqualTo(Instant.parse("2026-10-27T15:05:00Z"));
        assertThat(again.badges()).isEqualTo(result.badges());
        assertThat(earned.findAllByMemberIdOrderByIdAsc(1L))
                .singleElement()
                .satisfies(b -> assertThat(b.getEarnedAt()).isEqualTo(EARNED));
    }

    @Test
    void breakKeepsEarnedDatesAndOtherMembersAwardsAreNotVisible() {
        var history =
                TODAY.minusDays(8)
                        .datesUntil(TODAY.minusDays(1))
                        .map(date -> new StreakEntry(date, true))
                        .toList();
        var broken = new java.util.ArrayList<>(history);
        broken.add(new StreakEntry(TODAY.minusDays(1), false));
        growth.saveAndFlush(GrowthRecord.start(1L, TODAY.minusDays(20), broken, List.of()));
        earned.saveAndFlush(MemberBadge.awardStreak(1L, badge(3), BadgeStreakKind.DIET, 7, EARNED));
        earned.saveAndFlush(MemberBadge.awardStreak(1L, badge(7), BadgeStreakKind.DIET, 7, EARNED));
        earned.saveAndFlush(
                MemberBadge.awardStreak(
                        2L, badge(100), BadgeStreakKind.DIET, 100, EARNED.plusDays(1)));

        var result = queries.summary(1L);

        assertThat(result.diet().getCurrent()).isZero();
        assertThat(result.badges().stream().filter(b -> b.earnedAt() != null))
                .extracting(GrowthBadge::threshold)
                .containsExactly(3, 7);
        assertThat(result.badges().stream().filter(b -> b.earnedAt() != null))
                .allSatisfy(b -> assertThat(b.earnedAt().toLocalDateTime()).isEqualTo(EARNED));
    }

    @Test
    void rangeHasThirtyPastDaysAndTodayAndOnlyPersistedMealResults() {
        growth.saveAndFlush(GrowthRecord.start(1L, TODAY.minusDays(100), List.of(), List.of()));
        daily.saveAndFlush(DailyJudgment.record(1L, TODAY.minusDays(31), true));
        daily.saveAndFlush(DailyJudgment.record(1L, TODAY.minusDays(30), true));
        daily.saveAndFlush(DailyJudgment.record(1L, TODAY.minusDays(1), false));
        daily.saveAndFlush(DailyJudgment.record(1L, TODAY, true));
        daily.saveAndFlush(DailyJudgment.record(1L, TODAY.plusDays(1), false));
        daily.saveAndFlush(DailyJudgment.record(2L, TODAY.minusDays(2), false));

        var result = queries.summary(1L);

        assertThat(result.today()).isEqualTo(TODAY);
        assertThat(result.path().from()).isEqualTo(TODAY.minusDays(30));
        assertThat(result.path().to()).isEqualTo(TODAY);
        assertThat(result.path().days()).hasSize(31);
        assertThat(result.path().days().getFirst().dietAchieved()).isTrue();
        assertThat(result.path().days().get(28).dietAchieved()).isNull();
        assertThat(result.path().days().get(29).dietAchieved()).isFalse();
        assertThat(result.path().days().getLast().dietAchieved()).isTrue();
        assertThat(result.dietThisWeek())
                .extracting(StreakEntry::on)
                .containsExactly(TODAY.minusDays(1), TODAY);
    }

    @Test
    void startBoundaryAndRecoveredWeekDoNotGuessWorkoutDate() {
        LocalDate startedOn = LocalDate.of(2026, 10, 28);
        growth.saveAndFlush(GrowthRecord.start(1L, startedOn, List.of(), List.of()));
        daily.saveAndFlush(DailyJudgment.record(1L, startedOn.minusDays(1), true));
        weekly.saveAndFlush(WeeklyJudgment.recovered(1L, LocalDate.of(2026, 10, 26)));

        var path = queries.summary(1L).path();

        assertThat(path.from()).isEqualTo(startedOn);
        assertThat(path.days()).extracting(GrowthPath.Day::date).containsExactly(startedOn, TODAY);
        assertThat(path.days()).allSatisfy(d -> assertThat(d.dietAchieved()).isNull());
        assertThat(path.weeklyGoals())
                .containsExactly(new GrowthPath.Week(LocalDate.of(2026, 10, 26), true, true));
    }

    @Test
    void weeklyMissedAndUnknownRemainDifferentAndOwned() {
        growth.saveAndFlush(GrowthRecord.start(1L, TODAY.minusDays(60), List.of(), List.of()));
        weekly.saveAndFlush(WeeklyJudgment.record(1L, LocalDate.of(2026, 10, 12), false));
        weekly.saveAndFlush(WeeklyJudgment.record(2L, LocalDate.of(2026, 10, 19), true));

        var weeks = queries.summary(1L).path().weeklyGoals();

        assertThat(weeks.stream().filter(w -> w.weekStartDate().equals(LocalDate.of(2026, 10, 12))))
                .containsExactly(new GrowthPath.Week(LocalDate.of(2026, 10, 12), false, false));
        assertThat(weeks.stream().filter(w -> w.weekStartDate().equals(LocalDate.of(2026, 10, 19))))
                .containsExactly(new GrowthPath.Week(LocalDate.of(2026, 10, 19), null, false));
    }

    @Test
    void noGrowthKeepsLegacyWeekButPathIsEmptyAndDoesNotWrite() {
        daily.saveAndFlush(DailyJudgment.record(1L, TODAY.minusDays(1), true));
        weekly.saveAndFlush(WeeklyJudgment.recovered(1L, LocalDate.of(2026, 10, 26)));

        var result = queries.summary(1L);

        assertThat(result.started()).isFalse();
        assertThat(result.startedOn()).isNull();
        assertThat(result.dietThisWeek())
                .containsExactly(new StreakEntry(TODAY.minusDays(1), true));
        assertThat(result.path()).isEqualTo(new GrowthPath(null, null, List.of(), List.of()));
        assertThat(result.badges()).hasSize(8).allSatisfy(b -> assertThat(b.earnedAt()).isNull());
        assertThat(growth.existsByMemberId(1L)).isFalse();
        assertThat(earned.findAllByMemberIdOrderByIdAsc(1L)).isEmpty();
    }

    @Test
    void badgeCountDoesNotCauseNPlusOneQueriesOrWrites() {
        growth.saveAndFlush(GrowthRecord.start(1L, TODAY.minusDays(60), List.of(), List.of()));
        for (Badge badge : definitions.findAll()) {
            earned.save(
                    MemberBadge.awardStreak(
                            1L, badge, BadgeStreakKind.valueOf(badge.getCategory()), 100, EARNED));
        }
        entityManager.flush();
        entityManager.clear();
        var statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        boolean enabled = statistics.isStatisticsEnabled();
        statistics.setStatisticsEnabled(true);
        statistics.clear();
        try {
            assertThat(queries.summary(1L).badges()).hasSize(8);
            // 성장·식단·획득·정의·주간 판정의 다섯 번이며 뱃지별 추가 조회나 쓰기가 없다.
            // 이 테스트는 요약 조회만 직접 부른다. 지급 확인은 GrowthSummaryService가 같은 트랜잭션에서 따로 부른다(S15P31E101-638).
            assertThat(statistics.getPrepareStatementCount()).isEqualTo(5);
            assertThat(statistics.getEntityInsertCount()).isZero();
            assertThat(statistics.getEntityUpdateCount()).isZero();
            assertThat(statistics.getEntityDeleteCount()).isZero();
        } finally {
            statistics.setStatisticsEnabled(enabled);
        }
    }

    private Badge badge(int threshold) {
        return definitions.findAll().stream()
                .filter(b -> b.getThreshold() == threshold)
                .findFirst()
                .orElseThrow();
    }
}

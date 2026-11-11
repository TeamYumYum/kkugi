package com.ssafy.kkugi.domain.growth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import com.ssafy.kkugi.domain.growth.model.BadgeRepository;
import com.ssafy.kkugi.domain.growth.model.BadgeStreakKind;
import com.ssafy.kkugi.domain.growth.model.DailyJudgment;
import com.ssafy.kkugi.domain.growth.model.DailyJudgmentRepository;
import com.ssafy.kkugi.domain.growth.model.GrowthRecord;
import com.ssafy.kkugi.domain.growth.model.GrowthRecordRepository;
import com.ssafy.kkugi.domain.growth.model.MemberBadge;
import com.ssafy.kkugi.domain.growth.model.MemberBadgeRepository;
import com.ssafy.kkugi.domain.growth.model.StreakEntry;
import com.ssafy.kkugi.domain.growth.model.WeeklyJudgmentRepository;
import com.ssafy.kkugi.domain.meal.application.DailyNutritionView;
import com.ssafy.kkugi.domain.meal.application.MealQueryService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

// 플랜 S15P31E101-143 T7~T9. "이번 주"의 경계는 한국 시간 월요일 0시다(Q-GROWTH-09, REQ-NF-06).
@org.springframework.test.context.jdbc.Sql("/growth/badge-definitions.sql")
@SpringBootTest
@Transactional
class GrowthQueryServiceTest {
    @org.springframework.beans.factory.annotation.Autowired
    protected MemberBadgeRepository memberBadgeRepository;

    @Autowired private GrowthQueryService service;
    @Autowired private BadgeAwarder awarder;
    @Autowired private GrowthRecordRepository growthRecordRepository;
    @Autowired private DailyJudgmentRepository dailyJudgmentRepository;
    @Autowired private WeeklyJudgmentRepository weeklyJudgmentRepository;
    @MockitoBean private GrowthToday today;
    @MockitoBean private MealQueryService meals;
    @Autowired private BadgeRepository badgeRepository;
    @Autowired private JdbcTemplate jdbc;

    /**
     * 다른 테스트가 커밋해 남긴 성장 기록을 이 테스트 트랜잭션 안에서 비운다. 테스트가 끝나면 함께 롤백된다. 온보딩 테스트가 커밋하면 핸들러가 성장 기록을 만들고, 모든
     * 테스트가 같은 H2 메모리 DB를 쓰기 때문이다(리뷰 C2).
     */
    @BeforeEach
    void cleanGrowthTables() {
        memberBadgeRepository.deleteAllInBatch();
        dailyJudgmentRepository.deleteAllInBatch();
        weeklyJudgmentRepository.deleteAllInBatch();
        growthRecordRepository.deleteAllInBatch();
    }

    private static LocalDate d(int month, int day) {
        return LocalDate.of(2026, month, day);
    }

    private void judge(long memberId, int month, int day, boolean achieved) {
        dailyJudgmentRepository.saveAndFlush(
                DailyJudgment.record(memberId, d(month, day), achieved));
    }

    @Test
    void 오늘이_월요일이면_이번_주는_오늘_하루다() {
        given(today.get()).willReturn(d(10, 19));
        judge(1L, 10, 18, true);
        judge(1L, 10, 19, true);

        assertThat(service.summary(1L).dietThisWeek())
                .extracting(StreakEntry::on)
                .containsExactly(d(10, 19));
    }

    @Test
    void 오늘이_일요일이면_이번_주는_엿새_전_월요일부터다() {
        given(today.get()).willReturn(d(10, 25));
        judge(1L, 10, 18, true);
        judge(1L, 10, 19, true);
        judge(1L, 10, 25, false);

        assertThat(service.summary(1L).dietThisWeek())
                .extracting(StreakEntry::on)
                .containsExactly(d(10, 19), d(10, 25));
    }

    @Test
    void 성장_기록이_없어도_보관된_이번_주_판정은_보여_준다() {
        given(today.get()).willReturn(d(10, 21));
        judge(2L, 10, 20, true);

        GrowthSummary summary = service.summary(2L);

        assertThat(summary.started()).isFalse();
        assertThat(summary.startedOn()).isNull();
        assertThat(summary.diet().getCurrent()).isZero();
        assertThat(summary.workout().getCurrent()).isZero();
        assertThat(summary.dietThisWeek()).containsExactly(new StreakEntry(d(10, 20), true));
    }

    @Test
    void 성장_기록이_있으면_저장된_스트릭을_다시_세지_않고_돌려준다() {
        // 설계 결정 3. 저장 값과 판정 이력이 어긋나도 조회는 저장 값을 그대로 돌려준다
        given(today.get()).willReturn(d(10, 21));
        growthRecordRepository.saveAndFlush(
                GrowthRecord.start(
                        1L, d(9, 28), List.of(new StreakEntry(d(10, 1), true)), List.of()));

        GrowthSummary summary = service.summary(1L);

        assertThat(summary.started()).isTrue();
        assertThat(summary.diet().getCurrent()).isEqualTo(1);
        assertThat(summary.diet().getLastJudgedOn()).isEqualTo(d(10, 1));
    }

    @Test
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    void summaryIncludesJustAwardedBadge() {
        Long memberId = 454007L;
        LocalDate to = d(11, 5);
        given(today.get()).willReturn(to);
        given(meals.dailyNutritionTotals(memberId, to.minusDays(365), to))
                .willReturn(
                        List.of(
                                new DailyNutritionView(
                                        to,
                                        1,
                                        0,
                                        BigDecimal.ZERO,
                                        BigDecimal.ZERO,
                                        BigDecimal.ZERO)));
        // 지급은 별도로 커밋되므로 정의도 테스트의 미커밋 트랜잭션 밖에서 준비한다.
        jdbc.update(
                "INSERT INTO badge (code, name, description, category, condition_kind, threshold,"
                        + " created_at, updated_at) VALUES ('DIET_FIRST_RECORD', 'First meal', 'First"
                        + " meal', 'DIET', 'FIRST_RECORD', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");
        try {
            // 지급 뒤 요약을 새로 읽는다. 줄 뱃지가 있을 때 GrowthSummaryService가 하는 순서다(S15P31E101-454,
            // S15P31E101-638)
            awarder.awardIfEligible(memberId);
            GrowthSummary summary = service.summary(memberId);

            assertThat(summary.badges())
                    .filteredOn(b -> b.code().equals("DIET_FIRST_RECORD"))
                    .singleElement()
                    .satisfies(
                            b -> {
                                assertThat(b.earnedAt()).isNotNull();
                                assertThat(b.earnedAt().getOffset())
                                        .isEqualTo(ZoneOffset.ofHours(9));
                            });
            assertThat(memberBadgeRepository.findAllByMemberIdOrderByIdAsc(memberId)).hasSize(1);
        } finally {
            jdbc.update("DELETE FROM member_badge WHERE member_id = ?", memberId);
            jdbc.update("DELETE FROM badge WHERE code = 'DIET_FIRST_RECORD'");
        }
    }

    @Test
    void summaryKeepsStreakMilestoneBehaviour() {
        given(today.get()).willReturn(d(11, 5));
        GrowthRecord record =
                GrowthRecord.start(
                        1L,
                        d(10, 1),
                        List.of(
                                new StreakEntry(d(10, 1), true),
                                new StreakEntry(d(10, 2), true),
                                new StreakEntry(d(10, 3), true)),
                        List.of());
        growthRecordRepository.saveAndFlush(record);
        var badge =
                badgeRepository
                        .findAllByCategoryAndConditionKindOrderByThresholdAsc("DIET", "STREAK_DAYS")
                        .getFirst();
        var earnedAt = d(10, 4).atTime(9, 30);
        memberBadgeRepository.saveAndFlush(
                MemberBadge.awardStreak(1L, badge, BadgeStreakKind.DIET, 3, earnedAt));

        GrowthSummary summary = service.summary(1L);

        assertThat(summary.diet().getCurrent()).isEqualTo(3);
        assertThat(summary.diet().getLongest()).isEqualTo(3);
        assertThat(summary.badges())
                .filteredOn(b -> b.code().equals(badge.getCode()))
                .singleElement()
                .satisfies(
                        b ->
                                assertThat(b.earnedAt())
                                        .isEqualTo(earnedAt.atOffset(ZoneOffset.ofHours(9))));
        assertThat(memberBadgeRepository.findAllByMemberIdOrderByIdAsc(1L))
                .singleElement()
                .satisfies(b -> assertThat(b.getEvidenceStreakCount()).isEqualTo(3));
    }
}

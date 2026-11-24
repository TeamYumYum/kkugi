package com.ssafy.kkugi.domain.growth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;

import com.ssafy.kkugi.domain.growth.model.Badge;
import com.ssafy.kkugi.domain.growth.model.BadgeRepository;
import com.ssafy.kkugi.domain.growth.model.GrowthRecord;
import com.ssafy.kkugi.domain.growth.model.GrowthRecordRepository;
import com.ssafy.kkugi.domain.growth.model.MemberBadgeRepository;
import com.ssafy.kkugi.domain.meal.application.DailyNutritionView;
import com.ssafy.kkugi.domain.meal.application.MealQueryService;
import com.ssafy.kkugi.global.event.EventExecutorIdle;
import com.ssafy.kkugi.global.event.FirstRecordBadgePublications;
import jakarta.persistence.EntityManagerFactory;
import java.math.BigDecimal;
import java.sql.Connection;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 성장 조회가 뱃지를 지급하지 않는 순수한 읽기이고, 커넥션을 한 번만 빌리는지 본다. 플랜 S15P31E101-790 T1·T2(S15P31E101-638 T1·T8을
 * 이어받는다).
 *
 * <p>커넥션 수는 Hibernate 통계의 {@code getConnectCount()}로 센다. 세션이 커넥션을 요청한 횟수다. 다른 도메인의 조회(식사·운동)는 실제 빈을
 * 쓴다. 줄 뱃지가 있는 회원을 만들어야 하는 T1만 식사 합계를 바꿔 끼운다.
 */
@SpringBootTest
class GrowthSummaryServiceTest {
    private static final Long MEMBER = 638001L;
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 11);
    private static final LocalDate STARTED_ON = TODAY.minusDays(30);
    private static final LocalDateTime AWARDED_AT = TODAY.atTime(7, 15);

    @Autowired private GrowthSummaryService service;
    @MockitoSpyBean private GrowthRecorder recorder;
    @Autowired private GrowthMemberLocks memberLocks;
    @Autowired private BadgeRepository badges;
    @Autowired private GrowthRecordRepository growthRecords;
    @Autowired private MemberBadgeRepository earned;
    @Autowired private EntityManagerFactory entityManagerFactory;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ThreadPoolTaskExecutor eventExecutor;
    @MockitoSpyBean private MealQueryService meals;
    @MockitoSpyBean private GrowthQueryService queries;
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
        FirstRecordBadgePublications.deleteFor(jdbc, MEMBER);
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

    // T2
    @Test
    void 줄_뱃지가_없으면_커넥션을_한_번만_빌린다() {
        growthRecords.saveAndFlush(GrowthRecord.start(MEMBER, STARTED_ON, List.of(), List.of()));
        memberLocks.create(MEMBER);
        recorder.award(MEMBER, firstRecord("DIET"), AWARDED_AT);
        EventExecutorIdle.waitFor(eventExecutor);
        // 운동 첫 기록 뱃지가 남았지만 운동 기록이 없어 줄 수 없다. 운동하지 않는 다이어터의 평소 조회와 같다

        Measured<GrowthSummary> result = measure(() -> service.summary(MEMBER));

        assertThat(result.connections()).isEqualTo(1);
        assertThat(result.writes()).isZero();
        assertThat(result.value().badges())
                .filteredOn(b -> b.code().equals("DIET_FIRST_RECORD"))
                .singleElement()
                .satisfies(b -> assertThat(b.earnedAt()).isNotNull());
        assertThat(result.value().badges())
                .filteredOn(b -> b.code().equals("WORKOUT_FIRST_RECORD"))
                .singleElement()
                .satisfies(b -> assertThat(b.earnedAt()).isNull());
    }

    // T1
    @Test
    void 줄_뱃지가_있어도_성장_조회는_지급하지_않는다() {
        growthRecords.saveAndFlush(GrowthRecord.start(MEMBER, STARTED_ON, List.of(), List.of()));
        memberLocks.create(MEMBER);
        // 식사 기록이 있고 첫 식사 뱃지를 받지 않았다. 예전에는 성장 조회가 이 뱃지를 지급했다
        doReturn(List.of(day(TODAY, 1)))
                .when(meals)
                .dailyNutritionTotals(MEMBER, STARTED_ON, TODAY);

        Measured<GrowthSummary> result = measure(() -> service.summary(MEMBER));

        assertThat(earned.findAllByMemberIdOrderByIdAsc(MEMBER)).isEmpty();
        assertThat(result.writes()).isZero();
        assertThat(result.connections()).isEqualTo(1);
        assertThat(result.value().badges())
                .filteredOn(b -> b.code().equals("DIET_FIRST_RECORD"))
                .singleElement()
                .satisfies(b -> assertThat(b.earnedAt()).isNull());
    }

    // T2
    @Test
    void 성장_조회는_읽기_전용_REPEATABLE_READ_트랜잭션_하나다() {
        growthRecords.saveAndFlush(GrowthRecord.start(MEMBER, STARTED_ON, List.of(), List.of()));
        AtomicReference<Boolean> readOnly = new AtomicReference<>();
        AtomicReference<Integer> isolation = new AtomicReference<>();
        doAnswer(
                        invocation -> {
                            readOnly.set(
                                    TransactionSynchronizationManager
                                            .isCurrentTransactionReadOnly());
                            isolation.set(
                                    TransactionSynchronizationManager
                                            .getCurrentTransactionIsolationLevel());
                            return invocation.callRealMethod();
                        })
                .when(queries)
                .summary(MEMBER);

        service.summary(MEMBER);

        // 요약 조회는 바깥 트랜잭션에 참여하므로 격리 수준은 GrowthSummaryService의 읽기 트랜잭션이 정한다(리뷰 R1 F2 · R2 F2)
        assertThat(readOnly.get()).isTrue();
        assertThat(isolation.get()).isEqualTo(Connection.TRANSACTION_REPEATABLE_READ);
    }

    private Measured<GrowthSummary> measure(Supplier<GrowthSummary> call) {
        Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
        boolean enabled = statistics.isStatisticsEnabled();
        statistics.setStatisticsEnabled(true);
        statistics.clear();
        try {
            GrowthSummary value = call.get();
            long writes =
                    statistics.getEntityInsertCount()
                            + statistics.getEntityUpdateCount()
                            + statistics.getEntityDeleteCount();
            return new Measured<>(value, statistics.getConnectCount(), writes);
        } finally {
            statistics.setStatisticsEnabled(enabled);
        }
    }

    private Badge firstRecord(String category) {
        return badges.findAllByCategoryAndConditionKindOrderByThresholdAsc(category, "FIRST_RECORD")
                .getFirst();
    }

    private static DailyNutritionView day(LocalDate date, int count) {
        return new DailyNutritionView(
                date, count, 0, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
    }

    private record Measured<T>(T value, long connections, long writes) {}
}

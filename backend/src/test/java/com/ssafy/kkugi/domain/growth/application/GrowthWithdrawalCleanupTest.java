package com.ssafy.kkugi.domain.growth.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 플랜 S15P31E101-290 T8·T9. 탈퇴 처리(핸들러)가 실패해 남은 Growth 행을 정리 작업 한 번이 지우는지 실제 H2와 실제 커밋으로 확인한다. 탈퇴 여부는
 * 대역이 아니라 SQL로 만든 회원 행으로 정한다. 늦게 도착한 판정은 잠금 안의 탈퇴 확인이 이미 막으므로(S15P31E101-285), 여기서는 핸들러 실패로 남은 행만
 * 본다.
 */
class GrowthWithdrawalCleanupTest extends GrowthIntegrationTestSupport {

    /** 정리 창 안에 탈퇴한 회원. 탈퇴 처리가 실패해 행이 남았다 */
    private static final long A = 980_291L;

    /** 탈퇴하지 않은 회원 */
    private static final long B = 980_292L;

    /** Growth 행이 없는 탈퇴 회원 */
    private static final long C = 980_293L;

    /** 정리 창(7일) 밖에 탈퇴한 회원 */
    private static final long D = 980_294L;

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final List<String> TABLES =
            List.of(
                    "growth_record",
                    "growth_daily_judgment",
                    "growth_weekly_judgment",
                    "growth_member_lock",
                    "member_badge");

    @Autowired private GrowthWithdrawalCleanupScheduler cleanup;
    @Autowired private JdbcTemplate jdbc;

    @BeforeEach
    void seedMembers() {
        for (long id : List.of(A, B, C, D)) {
            insertActiveMember(id);
        }
    }

    @AfterEach
    void deleteMembers() {
        jdbc.update("delete from member where id in (?, ?, ?, ?)", A, B, C, D);
    }

    // T8
    @Test
    void 핸들러가_실패해_남은_탈퇴_회원_행을_정리한다() {
        seed(A);
        seed(D);
        // 탈퇴는 커밋됐지만 탈퇴 처리가 실패해 행이 그대로 남았다
        LocalDateTime now = LocalDateTime.now(SEOUL);
        withdraw(A, now.minusHours(1));
        withdraw(D, now.minusDays(8));
        assertThat(rowCounts(A)).allSatisfy((table, count) -> assertThat(count).isOne());

        cleanup.daily();

        assertThat(rowCounts(A)).allSatisfy((table, count) -> assertThat(count).isZero());
        // 정리 창 밖의 탈퇴 회원은 건드리지 않는다
        assertThat(rowCounts(D)).allSatisfy((table, count) -> assertThat(count).isOne());
    }

    // T9
    @Test
    void 탈퇴하지_않은_회원의_데이터는_그대로다_남은_행이_없는_탈퇴_회원에게_잠금_행을_남기지_않는다() {
        seed(B);
        Map<String, Integer> before = rowCounts(B);
        int dietDays = dietDays(B);
        withdraw(C, LocalDateTime.now(SEOUL).minusHours(1));

        cleanup.daily();

        assertThat(rowCounts(B))
                .isEqualTo(before)
                .allSatisfy((table, count) -> assertThat(count).isOne());
        assertThat(dietDays(B)).isEqualTo(dietDays).isOne();
        assertThat(rowCounts(C)).allSatisfy((table, count) -> assertThat(count).isZero());
    }

    private void insertActiveMember(long id) {
        LocalDateTime now = LocalDateTime.now(SEOUL);
        jdbc.update(
                "insert into member (id, status, role, created_at, updated_at)"
                        + " values (?, 'ACTIVE', 'USER', ?, ?)",
                id,
                now,
                now);
    }

    private void withdraw(long id, LocalDateTime at) {
        jdbc.update(
                "update member set status = 'DEACTIVATED', deactivated_at = ? where id = ?",
                at,
                id);
    }

    /**
     * 성장 시작, 하루 판정 하나, 주간 판정 하나로 네 테이블에 그 회원의 행을 하나씩 만든다.
     *
     * <p>주간 판정은 미달성으로 둔다. 달성으로 두면 운동 1주 뱃지가 함께 지급되어 테이블마다 행이 하나라는 이 테스트의 전제가 깨진다.
     */
    private void seed(long memberId) {
        service.start(memberId, d(9, 28));
        service.applyDailyResult(memberId, d(10, 1), true);
        service.applyWeeklyResult(memberId, d(9, 28), false);
        jdbc.update(
                "insert into member_badge (member_id, badge_id, earned_at, evidence_streak_count, created_at) "
                        + "select ?, id, CURRENT_TIMESTAMP, 3, CURRENT_TIMESTAMP from badge where code = 'DIET_STREAK_3_DAYS'",
                memberId);
    }

    private Map<String, Integer> rowCounts(long memberId) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (String table : TABLES) {
            counts.put(
                    table,
                    jdbc.queryForObject(
                            "select count(*) from " + table + " where member_id = ?",
                            Integer.class,
                            memberId));
        }
        return counts;
    }
}

package com.ssafy.kkugi.domain.growth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.BDDMockito.given;

import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.domain.member.event.MemberWithdrawn;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * S15P31E101-285 플랜 T8~T15, T19. 탈퇴 이벤트가 커밋된 뒤 Growth가 그 회원의 네 테이블을 지우는지, 그 뒤 늦게 도착한 판정이 행을 다시 만들지
 * 않는지 실제 H2와 실제 커밋으로 확인한다. 탈퇴 여부는 Member 공개 조회 대역으로 정한다. 대역의 기본값은 "탈퇴하지 않음"이다.
 */
class GrowthWithdrawalTest extends GrowthIntegrationTestSupport {

    private static final long A = 980_001L;
    private static final long B = 980_002L;
    private static final long C = 980_003L;
    private static final List<String> TABLES =
            List.of(
                    "growth_record",
                    "growth_daily_judgment",
                    "growth_weekly_judgment",
                    "growth_member_lock",
                    "member_badge");

    @MockitoBean private MemberOnboardingStatus memberStatus;
    @Autowired private ApplicationEventPublisher eventPublisher;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private JdbcTemplate jdbcTemplate;

    @Test
    void 탈퇴_이벤트_뒤_그_회원의_성장_행이_모두_지워진다() {
        seed(A);
        given(memberStatus.isWithdrawn(A)).willReturn(true);

        withdraw(A);

        assertThat(rowCounts(A)).allSatisfy((table, count) -> assertThat(count).isZero());
    }

    @Test
    void 다른_회원의_성장_행은_그대로다() {
        seed(A);
        seed(B);
        Map<String, Integer> before = rowCounts(B);
        int dietDays = dietDays(B);
        given(memberStatus.isWithdrawn(A)).willReturn(true);

        withdraw(A);

        assertThat(rowCounts(B))
                .isEqualTo(before)
                .allSatisfy((table, count) -> assertThat(count).isOne());
        assertThat(dietDays(B)).isEqualTo(dietDays).isOne();
    }

    @Test
    void 같은_이벤트를_두번_받아도_실패하지_않는다() {
        seed(A);
        given(memberStatus.isWithdrawn(A)).willReturn(true);

        withdraw(A);
        assertThatCode(() -> withdraw(A)).doesNotThrowAnyException();

        assertThat(rowCounts(A)).allSatisfy((table, count) -> assertThat(count).isZero());
    }

    @Test
    void 성장_행이_없는_회원의_탈퇴도_행을_남기지_않는다() {
        given(memberStatus.isWithdrawn(C)).willReturn(true);

        assertThatCode(() -> withdraw(C)).doesNotThrowAnyException();

        assertThat(rowCounts(C)).allSatisfy((table, count) -> assertThat(count).isZero());
    }

    @Test
    void 탈퇴_뒤_늦게_도착한_하루_판정은_행을_다시_만들지_않는다() {
        seed(A);
        given(memberStatus.isWithdrawn(A)).willReturn(true);
        withdraw(A);

        assertThatCode(() -> service.applyDailyResult(A, d(10, 2), true))
                .doesNotThrowAnyException();

        assertThat(rowCounts(A)).allSatisfy((table, count) -> assertThat(count).isZero());
    }

    @Test
    void 탈퇴_뒤_늦게_도착한_주간_판정은_행을_다시_만들지_않는다() {
        seed(A);
        given(memberStatus.isWithdrawn(A)).willReturn(true);
        withdraw(A);

        assertThatCode(() -> service.applyWeeklyResult(A, d(10, 5), false))
                .doesNotThrowAnyException();

        assertThat(rowCounts(A)).allSatisfy((table, count) -> assertThat(count).isZero());
    }

    // 리뷰 R1 F1·R2 F1. 운영 문의 복구 경로도 잠금 직후 탈퇴를 확인한다
    @Test
    void 탈퇴_뒤_늦게_도착한_문의_복구는_행을_다시_만들지_않는다() {
        seed(A);
        given(memberStatus.isWithdrawn(A)).willReturn(true);
        withdraw(A);

        assertThatCode(() -> service.recoverWeeklyResult(A, d(10, 5))).doesNotThrowAnyException();

        assertThat(rowCounts(A)).allSatisfy((table, count) -> assertThat(count).isZero());
    }

    @Test
    void 탈퇴_뒤_늦게_도착한_성장_시작은_행을_만들지_않는다() {
        given(memberStatus.isWithdrawn(A)).willReturn(true);
        withdraw(A);

        assertThatCode(() -> service.start(A, d(10, 1))).doesNotThrowAnyException();

        assertThat(rowCounts(A)).allSatisfy((table, count) -> assertThat(count).isZero());
    }

    @Test
    void 탈퇴하지_않은_회원의_판정은_그대로_반영된다() {
        service.start(B, d(9, 28));

        service.applyDailyResult(B, d(10, 1), true);

        assertThat(dailyJudgmentRepository.findAllByMemberIdOrderByGoalDateAsc(B)).hasSize(1);
        assertThat(dietDays(B)).isOne();
        assertThat(memberLockRepository.existsByMemberId(B)).isTrue();
    }

    private void withdraw(long memberId) {
        transactionTemplate.executeWithoutResult(
                status -> eventPublisher.publishEvent(new MemberWithdrawn(memberId)));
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
        jdbcTemplate.update(
                "insert into member_badge (member_id, badge_id, earned_at, evidence_streak_count, created_at) "
                        + "select ?, id, CURRENT_TIMESTAMP, 3, CURRENT_TIMESTAMP from badge where code = 'DIET_STREAK_3_DAYS'",
                memberId);
    }

    private Map<String, Integer> rowCounts(long memberId) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (String table : TABLES) {
            counts.put(
                    table,
                    jdbcTemplate.queryForObject(
                            "select count(*) from " + table + " where member_id = ?",
                            Integer.class,
                            memberId));
        }
        return counts;
    }
}

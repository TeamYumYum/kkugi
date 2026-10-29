package com.ssafy.kkugi.domain.growth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * S15P31E101-285 플랜 T16·T17. 탈퇴 삭제와 판정 반영이 같은 회원의 잠금 행에서 겹칠 때, 어느 쪽이 먼저 잠금을 잡아도 그 회원의 Growth 행이 남지
 * 않는다.
 *
 * <p>방식은 {@link GrowthMemberLockTest}를 따른다. 앞 스레드가 잠금을 쥔 채 커밋 전에 머무는 동안 뒤쪽 처리를 시작하고, 뒤쪽이 실제로 기다렸는지
 * 잰다. 테스트를 트랜잭션으로 감싸지 않아 실제 커밋이 일어난다.
 */
class GrowthWithdrawalConcurrencyTest extends GrowthIntegrationTestSupport {

    private static final long A = 980_101L;

    /** 앞 스레드가 잠금을 쥐고 머무는 시간. H2의 잠금 대기 한도보다 넉넉히 짧게 둔다. */
    private static final long HOLD_MILLIS = 400;

    private static final List<String> TABLES =
            List.of(
                    "growth_record",
                    "growth_daily_judgment",
                    "growth_weekly_judgment",
                    "growth_member_lock",
                    "member_badge");

    @MockitoBean private MemberOnboardingStatus memberStatus;
    @Autowired private GrowthRecorder recorder;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private JdbcTemplate jdbcTemplate;

    @Test
    void 판정이_잠금을_쥔_동안_삭제는_기다렸다가_판정_행까지_지운다() throws Exception {
        service.start(A, d(9, 28));
        CountDownLatch written = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        // 판정은 탈퇴 전에 탈퇴 여부를 읽고 판정 기록을 쓴 뒤, 커밋 전에 머문다
        Thread judgment =
                new Thread(
                        () -> {
                            try {
                                transactionTemplate.executeWithoutResult(
                                        status -> {
                                            recorder.applyDaily(A, d(10, 1), true);
                                            written.countDown();
                                            sleep(HOLD_MILLIS);
                                        });
                            } catch (Throwable e) {
                                failure.set(e);
                                written.countDown();
                            }
                        });
        judgment.start();
        assertThat(written.await(10, TimeUnit.SECONDS)).isTrue();

        long startedAt = System.nanoTime();
        service.erase(A);
        long waitedMillis = (System.nanoTime() - startedAt) / 1_000_000;
        judgment.join();

        assertThat(failure.get()).isNull();
        assertThat(waitedMillis).isGreaterThanOrEqualTo(HOLD_MILLIS / 2);
        assertNoRows(A);
    }

    @Test
    void 삭제가_잠금을_쥔_동안_도착한_판정은_행을_남기지_않는다() throws Exception {
        service.start(A, d(9, 28));
        service.applyDailyResult(A, d(10, 1), true);
        // 탈퇴는 판정이 잠금을 기다리는 동안 커밋된다. 그 전에 읽으면 "탈퇴하지 않음"이다. 잠금을 얻은 뒤에 확인해야만 탈퇴를 본다(리뷰 R1 F2)
        AtomicBoolean withdrawn = new AtomicBoolean(false);
        given(memberStatus.isWithdrawn(A)).willAnswer(invocation -> withdrawn.get());
        CountDownLatch erased = new CountDownLatch(1);
        AtomicReference<Throwable> failure = new AtomicReference<>();
        // 탈퇴 삭제가 잠금 행까지 지운 뒤 커밋 전에 머물고, 커밋 직전에 탈퇴를 참으로 바꾼다
        Thread eraser =
                new Thread(
                        () -> {
                            try {
                                transactionTemplate.executeWithoutResult(
                                        status -> {
                                            recorder.erase(A);
                                            erased.countDown();
                                            sleep(HOLD_MILLIS);
                                            withdrawn.set(true);
                                        });
                            } catch (Throwable e) {
                                failure.set(e);
                                erased.countDown();
                            }
                        });
        eraser.start();
        assertThat(erased.await(10, TimeUnit.SECONDS)).isTrue();

        long startedAt = System.nanoTime();
        service.applyDailyResult(A, d(10, 2), true);
        long waitedMillis = (System.nanoTime() - startedAt) / 1_000_000;
        eraser.join();

        assertThat(failure.get()).isNull();
        assertThat(waitedMillis).isGreaterThanOrEqualTo(HOLD_MILLIS / 2);
        assertNoRows(A);
    }

    private void assertNoRows(long memberId) {
        for (String table : TABLES) {
            assertThat(
                            jdbcTemplate.queryForObject(
                                    "select count(*) from " + table + " where member_id = ?",
                                    Integer.class,
                                    memberId))
                    .as(table)
                    .isZero();
        }
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }
}

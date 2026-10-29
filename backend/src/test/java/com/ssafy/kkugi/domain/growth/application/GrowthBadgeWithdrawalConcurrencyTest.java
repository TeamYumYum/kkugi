package com.ssafy.kkugi.domain.growth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

class GrowthBadgeWithdrawalConcurrencyTest extends GrowthIntegrationTestSupport {
    @MockitoBean MemberOnboardingStatus memberStatus;
    @Autowired GrowthRecorder recorder;
    @Autowired TransactionTemplate transactions;

    // T13: each first transaction holds the member lock while the other starts.
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void awardRacesWithErase(boolean eraseFirst) throws Exception {
        startWithDiet(1L, 1, 2);
        var withdrawn = new AtomicBoolean();
        given(memberStatus.isWithdrawn(1L)).willAnswer(inv -> withdrawn.get());
        var locked = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var first =
                    pool.submit(
                            () ->
                                    transactions.executeWithoutResult(
                                            tx -> {
                                                if (eraseFirst) recorder.erase(1L);
                                                else recorder.applyDaily(1L, d(10, 3), true);
                                                locked.countDown();
                                                try {
                                                    if (!release.await(10, TimeUnit.SECONDS))
                                                        throw new IllegalStateException("timeout");
                                                } catch (InterruptedException e) {
                                                    Thread.currentThread().interrupt();
                                                    throw new RuntimeException(e);
                                                }
                                                withdrawn.set(true);
                                            }));
            assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();
            var secondStarted = new CountDownLatch(1);
            var second =
                    pool.submit(
                            () -> {
                                secondStarted.countDown();
                                if (eraseFirst) service.applyDailyResult(1L, d(10, 3), true);
                                else service.erase(1L);
                            });
            try {
                assertThat(secondStarted.await(10, TimeUnit.SECONDS)).isTrue();
                assertThatThrownBy(() -> second.get(150, TimeUnit.MILLISECONDS))
                        .isInstanceOf(TimeoutException.class);
            } finally {
                release.countDown();
            }
            first.get(20, TimeUnit.SECONDS);
            second.get(20, TimeUnit.SECONDS);
        }
        assertThat(memberBadgeRepository.findAllByMemberIdOrderByIdAsc(1L)).isEmpty();
        assertThat(growthRecordRepository.findByMemberId(1L)).isEmpty();
        assertThat(dailyJudgmentRepository.findAllByMemberIdOrderByGoalDateAsc(1L)).isEmpty();
        assertThat(memberLockRepository.existsByMemberId(1L)).isFalse();
    }
}

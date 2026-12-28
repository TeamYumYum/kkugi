package com.ssafy.kkugi.domain.workout.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.domain.workout.WorkoutRecordFixtures;
import com.ssafy.kkugi.domain.workout.WorkoutWithdrawalFixtures;
import com.ssafy.kkugi.domain.workout.model.WorkoutMemberLockRepository;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 운동 기록 저장과 탈퇴 정리가 회원 잠금 행을 기다리는지 본다. 잠금이 빠지면 기본 빌드에서 바로 드러나게 한다. MySQL의 데드락과 판정 결과는 {@link
 * WorkoutSessionStoreConcurrencyIT}가 본다.
 */
class WorkoutMemberLockTest extends WorkoutWithdrawalFixtures {

    @Autowired private WorkoutMemberLockRepository memberLocks;
    @Autowired private TransactionTemplate transactions;

    @Test
    void 저장은_같은_회원의_잠금이_풀릴_때까지_기다린다() throws Exception {
        var data = WorkoutRecordFixtures.data(exerciseId);

        var result =
                whileLocked(
                        MEMBER_A, () -> sessionService.store(MEMBER_A, UUID.randomUUID(), data));

        assertThat(result.status()).isEqualTo(WorkoutSessionStoreResult.Status.CREATED);
    }

    @Test
    void 저장은_다른_회원의_잠금을_기다리지_않는다() throws Exception {
        var data = WorkoutRecordFixtures.data(exerciseId);
        try (var executor = Executors.newSingleThreadExecutor()) {
            var result =
                    transactions.execute(
                            status -> {
                                memberLocks.findForUpdateByMemberId(MEMBER_A).orElseThrow();
                                return get(
                                        executor.submit(
                                                () ->
                                                        sessionService.store(
                                                                MEMBER_B,
                                                                UUID.randomUUID(),
                                                                data)));
                            });
            assertThat(result.status()).isEqualTo(WorkoutSessionStoreResult.Status.CREATED);
        }
    }

    @Test
    void 탈퇴_정리는_진행_중인_저장을_기다린_뒤_그_기록까지_지운다() throws Exception {
        var data = WorkoutRecordFixtures.data(exerciseId);
        try (var executor = Executors.newSingleThreadExecutor()) {
            Future<?> erase =
                    transactions.execute(
                            status -> {
                                // 잠금을 쥔 채 새 기록을 쓰고 아직 커밋하지 않은 저장
                                sessionService.store(MEMBER_A, UUID.randomUUID(), data);
                                var future = executor.submit(() -> eraser.erase(MEMBER_A));
                                assertStillWaiting(future);
                                return future;
                            });
            erase.get(10, TimeUnit.SECONDS);
        }

        assertThat(owned(MEMBER_A).values()).containsOnly(0L);
        assertThat(memberLocks.existsByMemberId(MEMBER_A)).isFalse();
    }

    private <T> T whileLocked(long member, Callable<T> task) throws Exception {
        try (var executor = Executors.newSingleThreadExecutor()) {
            Future<T> pending =
                    transactions.execute(
                            status -> {
                                memberLocks.findForUpdateByMemberId(member).orElseThrow();
                                var future = executor.submit(task);
                                assertStillWaiting(future);
                                return future;
                            });
            return pending.get(10, TimeUnit.SECONDS);
        }
    }

    private static void assertStillWaiting(Future<?> future) {
        assertThatThrownBy(() -> future.get(300, TimeUnit.MILLISECONDS))
                .isInstanceOf(TimeoutException.class);
    }

    private static <T> T get(Future<T> future) {
        try {
            return future.get(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new AssertionError("다른 회원의 저장이 끝나지 않았다", e);
        }
    }
}

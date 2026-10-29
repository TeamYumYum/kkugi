package com.ssafy.kkugi.domain.growth.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.growth.model.DailyJudgmentRepository;
import com.ssafy.kkugi.domain.growth.model.GrowthMemberLockRepository;
import com.ssafy.kkugi.domain.growth.model.GrowthRecordRepository;
import com.ssafy.kkugi.domain.growth.model.WeeklyJudgmentRepository;
import java.time.LocalDate;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * 리뷰 R1 F1·R2 F1·F2. 회원별 잠금 행이 <b>실제로</b> 같은 회원의 처리를 직렬화하는지 확인한다.
 *
 * <p>{@link GrowthIntegrationTestSupport#pauseBeforeMemberLock}을 쓰는 동시성 테스트는 엇갈림 지점이 잠금 획득 이전이라, 뒤
 * 스레드가 앞 스레드의 커밋을 기다린 뒤에야 이력을 읽는다. 그래서 결과는 옳게 나오지만 잠금이 없어도 같은 결과가 나온다. 이 테스트는 그 빈자리를 메운다.
 * {@code @Lock(PESSIMISTIC_WRITE)}를 지우거나 {@code GrowthRecorder.lockActiveMember} 호출을 빼면 대기 시간이 사라져
 * 실패한다.
 *
 * <p>방식은 {@code DailyGoalJudgeWriterConcurrencyTest}의 선례를 따른다. 앞 스레드가 잠금을 쥔 채 머무는 동안 뒤 스레드가 같은 회원의
 * 반영을 시작하고, 뒤 스레드가 실제로 기다렸는지를 잰다. 테스트를 트랜잭션으로 감싸지 않아 실제 커밋이 일어난다.
 */
@org.springframework.test.context.jdbc.Sql("/growth/badge-definitions.sql")
@SpringBootTest
class GrowthMemberLockTest {

    private static final long MEMBER = 960_001L;
    private static final LocalDate WEEK = LocalDate.of(2026, 9, 28);

    /** 앞 스레드가 잠금을 쥐고 머무는 시간. H2의 잠금 대기 한도보다 넉넉히 짧게 둔다. */
    private static final long HOLD_MILLIS = 400;

    @Autowired private GrowthService service;
    @Autowired private GrowthMemberLockRepository memberLockRepository;
    @Autowired private GrowthRecordRepository growthRecordRepository;
    @Autowired private DailyJudgmentRepository dailyJudgmentRepository;
    @Autowired private WeeklyJudgmentRepository weeklyJudgmentRepository;
    @Autowired private TransactionTemplate transactionTemplate;

    @AfterEach
    void cleanUp() {
        weeklyJudgmentRepository
                .findAllByMemberIdOrderByWeekStartDateAsc(MEMBER)
                .forEach(weeklyJudgmentRepository::delete);
        dailyJudgmentRepository
                .findAllByMemberIdOrderByGoalDateAsc(MEMBER)
                .forEach(dailyJudgmentRepository::delete);
        growthRecordRepository.findByMemberId(MEMBER).ifPresent(growthRecordRepository::delete);
        deleteLock(MEMBER);
    }

    @Test
    void 잠금을_쥔_처리가_끝날_때까지_같은_회원의_다음_처리가_기다린다() throws Exception {
        service.start(MEMBER, WEEK);
        assertThat(memberLockRepository.existsByMemberId(MEMBER)).isTrue();

        CountDownLatch locked = new CountDownLatch(1);
        Thread holder =
                new Thread(
                        () ->
                                transactionTemplate.executeWithoutResult(
                                        status -> {
                                            memberLockRepository
                                                    .findForUpdateByMemberId(MEMBER)
                                                    .orElseThrow();
                                            locked.countDown();
                                            sleep(HOLD_MILLIS);
                                        }));
        holder.start();
        assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();

        long startedAt = System.nanoTime();
        service.applyWeeklyResult(MEMBER, WEEK, true);
        long waitedMillis = (System.nanoTime() - startedAt) / 1_000_000;
        holder.join();

        // 잠금이 없으면 이 반영은 즉시 끝난다. 앞 스레드가 쥐고 있던 만큼 기다렸어야 한다
        assertThat(waitedMillis)
                .as("같은 회원의 처리가 잠금 행에서 기다렸다")
                .isGreaterThanOrEqualTo(HOLD_MILLIS / 2);
        assertThat(weeklyJudgmentRepository.findAllByMemberIdOrderByWeekStartDateAsc(MEMBER))
                .hasSize(1);
        assertThat(growthRecordRepository.findByMemberId(MEMBER).orElseThrow())
                .satisfies(
                        record -> assertThat(record.getWorkoutStreak().getCurrent()).isEqualTo(1));
    }

    @Test
    void 다른_회원의_처리는_서로_기다리지_않는다() throws Exception {
        // 잠금이 회원별인지 확인한다. 전역 잠금이면 이 테스트가 실패한다
        long other = MEMBER + 1;
        try {
            service.start(MEMBER, WEEK);
            service.start(other, WEEK);

            CountDownLatch locked = new CountDownLatch(1);
            Thread holder =
                    new Thread(
                            () ->
                                    transactionTemplate.executeWithoutResult(
                                            status -> {
                                                memberLockRepository
                                                        .findForUpdateByMemberId(MEMBER)
                                                        .orElseThrow();
                                                locked.countDown();
                                                sleep(HOLD_MILLIS);
                                            }));
            holder.start();
            assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();

            long startedAt = System.nanoTime();
            service.applyWeeklyResult(other, WEEK, true);
            long waitedMillis = (System.nanoTime() - startedAt) / 1_000_000;
            holder.join();

            assertThat(waitedMillis).as("다른 회원이라 기다리지 않았다").isLessThan(HOLD_MILLIS / 2);
        } finally {
            weeklyJudgmentRepository
                    .findAllByMemberIdOrderByWeekStartDateAsc(other)
                    .forEach(weeklyJudgmentRepository::delete);
            growthRecordRepository.findByMemberId(other).ifPresent(growthRecordRepository::delete);
            deleteLock(other);
        }
    }

    /** 잠금 행을 지운다. {@code findForUpdateByMemberId}는 비관적 잠금이라 트랜잭션 밖에서는 쓸 수 없다. */
    private void deleteLock(long memberId) {
        memberLockRepository.findAll().stream()
                .filter(lock -> lock.getMemberId() == memberId)
                .forEach(memberLockRepository::delete);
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

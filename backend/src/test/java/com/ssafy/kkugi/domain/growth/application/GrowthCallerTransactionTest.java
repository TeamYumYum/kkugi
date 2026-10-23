package com.ssafy.kkugi.domain.growth.application;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

// 리뷰 C1. 호출자에게 트랜잭션이 있어도 재시도, 중복 무시, 저장이 그대로 동작하는지 확인한다. 판정 결과 핸들러는
// 아직 없으므로(ADR-0008, 플랜 U16) 바깥 트랜잭션과 커밋 뒤 콜백을 직접 만들어 부른다. 온보딩 핸들러는 MemberOnboardedHandlerTest가 본다.
// 2026-10-23 S15P31E101-225: 이름에 "동시에"라고 적힌 테스트들의 엇갈림 지점은 회원별 잠금을 잡기 전으로 옮겨졌다.
// 회원별 잠금이 같은 회원의 처리를 직렬화하므로 업무 트랜잭션 안에서 두 스레드를 교차시킬 수 없기 때문이다.
// 그래서 이 테스트들이 고정하는 것은 "거의 동시에 출발한 두 반영이 도착 순서와 무관하게 모두 정확히 반영된다"이다.
// 잠금이 실제로 직렬화하는지는 GrowthMemberLockTest가 따로 확인한다(리뷰 R1 F1·R2 F1·F2).
class GrowthCallerTransactionTest extends GrowthIntegrationTestSupport {

    @Autowired private PlatformTransactionManager transactionManager;

    private Runnable inOuterTransaction(Runnable call) {
        TransactionTemplate outer = new TransactionTemplate(transactionManager);
        outer.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        return () -> outer.executeWithoutResult(status -> call.run());
    }

    @Test
    void 바깥_트랜잭션_안에서_불러도_동시에_온_두_결과가_재시도로_모두_반영된다() throws Exception {
        startWithDiet(1L, 16, 17, 18);

        interleave(
                inOuterTransaction(() -> service.applyDailyResult(1L, d(10, 19), true)),
                inOuterTransaction(() -> service.applyDailyResult(1L, d(10, 20), true)),
                this::pauseBeforeMemberLock);

        assertThat(dietDays(1L)).isEqualTo(5);
        assertThat(dailyJudgmentRepository.existsByMemberIdAndGoalDate(1L, d(10, 19))).isTrue();
        assertThat(dailyJudgmentRepository.existsByMemberIdAndGoalDate(1L, d(10, 20))).isTrue();
    }

    @Test
    void 바깥_트랜잭션_안에서_같은_날짜가_동시에_와도_오류_없이_한_번만_반영된다() throws Exception {
        startWithDiet(1L, 16, 17, 18);

        interleave(
                inOuterTransaction(() -> service.applyDailyResult(1L, d(10, 19), true)),
                inOuterTransaction(() -> service.applyDailyResult(1L, d(10, 19), true)),
                this::pauseBeforeMemberLock);

        assertThat(dailyJudgmentRepository.findAllByMemberIdOrderByGoalDateAsc(1L))
                .filteredOn(j -> j.getGoalDate().equals(d(10, 19)))
                .hasSize(1);
        assertThat(dietDays(1L)).isEqualTo(4);
    }

    @Test
    void 커밋_뒤_콜백에서_불러도_판정이_저장된다() {
        // @TransactionalEventListener(AFTER_COMMIT) 핸들러가 불리는 시점과 같다
        startWithDiet(1L, 16, 17, 18);

        new TransactionTemplate(transactionManager)
                .executeWithoutResult(
                        status ->
                                TransactionSynchronizationManager.registerSynchronization(
                                        new TransactionSynchronization() {
                                            @Override
                                            public void afterCommit() {
                                                service.applyDailyResult(1L, d(10, 19), true);
                                            }
                                        }));

        assertThat(dailyJudgmentRepository.existsByMemberIdAndGoalDate(1L, d(10, 19))).isTrue();
        assertThat(dietDays(1L)).isEqualTo(4);
    }
}

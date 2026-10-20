package com.ssafy.kkugi.domain.growth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;

import com.ssafy.kkugi.domain.growth.model.GrowthRecord;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

// 리뷰 C1. 호출자에게 트랜잭션이 있어도 재시도, 중복 무시, 저장이 그대로 동작하는지 확인한다. 판정 결과 핸들러는
// 아직 없으므로(ADR-0008, 플랜 U16) 바깥 트랜잭션과 커밋 뒤 콜백을 직접 만들어 부른다. 온보딩 핸들러는 MemberOnboardedHandlerTest가 본다.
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
                answer ->
                        doAnswer(answer)
                                .when(growthRecordRepository)
                                .save(any(GrowthRecord.class)));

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
                answer ->
                        doAnswer(answer)
                                .when(dailyJudgmentRepository)
                                .existsByMemberIdAndGoalDate(anyLong(), any(LocalDate.class)));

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

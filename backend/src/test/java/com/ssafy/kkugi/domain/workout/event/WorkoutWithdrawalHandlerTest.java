package com.ssafy.kkugi.domain.workout.event;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.ssafy.kkugi.domain.member.event.MemberWithdrawn;
import com.ssafy.kkugi.domain.workout.WorkoutWithdrawalFixtures;
import com.ssafy.kkugi.domain.workout.application.WorkoutMemberDataEraser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/** 플랜 S15P31E101-284 인수 테스트 T9~T12. 탈퇴 이벤트를 실제 트랜잭션 안에서 발행해 커밋 뒤 삭제를 확인한다. */
@ExtendWith(OutputCaptureExtension.class)
class WorkoutWithdrawalHandlerTest extends WorkoutWithdrawalFixtures {

    @Autowired ApplicationEventPublisher publisher;
    @Autowired PlatformTransactionManager transactions;
    TransactionTemplate tx;

    @BeforeEach
    void prepareTransaction() {
        tx = new TransactionTemplate(transactions);
    }

    @Test
    void 탈퇴가_커밋되면_운동_데이터가_지워진다() {
        assertSeeded(MEMBER_A);
        var ownedBefore = owned(MEMBER_A);
        var totalsBefore = totals();
        var otherBefore = owned(MEMBER_B);

        tx.executeWithoutResult(status -> publisher.publishEvent(new MemberWithdrawn(MEMBER_A)));

        assertErased(MEMBER_A, ownedBefore, totalsBefore);
        assertThat(owned(MEMBER_B)).isEqualTo(otherBefore);
    }

    @Test
    void 롤백된_탈퇴의_이벤트로는_지우지_않는다() {
        var ownedBefore = owned(MEMBER_A);

        tx.executeWithoutResult(
                status -> {
                    publisher.publishEvent(new MemberWithdrawn(MEMBER_A));
                    status.setRollbackOnly();
                });

        assertThat(owned(MEMBER_A)).isEqualTo(ownedBefore);
    }

    @Test
    void 같은_이벤트를_두번_받아도_실패하지_않는다() {
        var ownedBefore = owned(MEMBER_A);
        var totalsBefore = totals();
        var otherBefore = owned(MEMBER_B);

        tx.executeWithoutResult(status -> publisher.publishEvent(new MemberWithdrawn(MEMBER_A)));
        assertThatCode(
                        () ->
                                tx.executeWithoutResult(
                                        status ->
                                                publisher.publishEvent(
                                                        new MemberWithdrawn(MEMBER_A))))
                .doesNotThrowAnyException();

        assertErased(MEMBER_A, ownedBefore, totalsBefore);
        assertThat(owned(MEMBER_B)).isEqualTo(otherBefore);
    }

    @Test
    void 삭제가_실패해도_예외를_던지지_않는다(CapturedOutput output) {
        var failing = mock(WorkoutMemberDataEraser.class);
        doThrow(new IllegalStateException("잠금 대기 초과")).when(failing).erase(MEMBER_A);
        var handler = new WorkoutWithdrawalHandler(failing);

        assertThatCode(() -> handler.on(new MemberWithdrawn(MEMBER_A))).doesNotThrowAnyException();

        verify(failing).erase(MEMBER_A);
        assertThat(output.getAll())
                .contains("탈퇴 회원의 운동 데이터 삭제에 실패했다")
                .contains("memberId=" + MEMBER_A);
    }
}

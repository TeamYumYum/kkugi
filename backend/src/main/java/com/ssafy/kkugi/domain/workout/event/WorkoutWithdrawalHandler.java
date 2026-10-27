package com.ssafy.kkugi.domain.workout.event;

import com.ssafy.kkugi.domain.member.event.MemberWithdrawn;
import com.ssafy.kkugi.domain.workout.application.WorkoutMemberDataEraser;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 회원이 탈퇴하면 그 회원의 운동 기록, 루틴, 일정을 지운다(REQ-MEMBER-10, Q-NF-04, ADR-0008). 탈퇴가 커밋된 뒤에만 받으므로 롤백된 탈퇴에서는
 * 지우지 않는다. 같은 이벤트를 두 번 받아도 두 번째는 지울 행이 없다.
 *
 * <p>이름에 컨텍스트를 붙인다. 다른 컨텍스트도 같은 이벤트의 핸들러를 두므로 단순 이름이 같으면 빈 이름이 겹친다(플랜 S15P31E101-284 7장).
 *
 * <p>삭제에 실패하면 회원 ID와 함께 오류 로그를 남기고 다시 던지지 않는다. 탈퇴는 이미 커밋되어 되돌릴 수 없고, 삭제는 한 트랜잭션이라 일부만 지워진 상태는 남지
 * 않는다. 잠금 실패도 같게 처리하며, 남은 행은 매일 도는 정리 작업({@code WorkoutWithdrawalCleanupScheduler},
 * S15P31E101-290)이 지운다(플랜 7장 U1·U2).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WorkoutWithdrawalHandler {

    private final WorkoutMemberDataEraser eraser;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(MemberWithdrawn event) {
        try {
            eraser.erase(event.memberId());
        } catch (RuntimeException e) {
            log.error("탈퇴 회원의 운동 데이터 삭제에 실패했다. memberId={}", event.memberId(), e);
        }
    }
}

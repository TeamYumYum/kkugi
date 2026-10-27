package com.ssafy.kkugi.domain.coaching.event;

import com.ssafy.kkugi.domain.coaching.application.CoachingMemberEraser;
import com.ssafy.kkugi.domain.member.event.MemberWithdrawn;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 회원이 탈퇴하면 그 회원의 Coaching 데이터를 지운다(REQ-MEMBER-10, Q-NF-04, ADR-0008, 플랜 S15P31E101-285 D4). 탈퇴가 커밋된
 * 뒤에만 받는다. 같은 이벤트가 두 번 와도 두 번째는 지울 행이 없다.
 *
 * <p>클래스 이름에 컨텍스트 이름을 붙인다. 다른 컨텍스트의 탈퇴 핸들러와 단순 이름이 같으면 빈 이름이 겹쳐 기동이 실패한다.
 *
 * <p>실패하면 회원 ID와 함께 오류 로그만 남기고 다시 던지지 않는다. 탈퇴는 이미 커밋되었다. 남은 행은 매일 도는 정리 작업({@code
 * CoachingWithdrawalCleanupScheduler}, S15P31E101-290)이 다시 지운다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CoachingWithdrawalHandler {

    private final CoachingMemberEraser eraser;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(MemberWithdrawn event) {
        try {
            eraser.erase(event.memberId());
        } catch (RuntimeException e) {
            log.error("탈퇴 회원의 Coaching 데이터 삭제에 실패했다. memberId={}", event.memberId(), e);
        }
    }
}

package com.ssafy.kkugi.domain.meal.event;

import com.ssafy.kkugi.domain.meal.application.MealWithdrawalWriter;
import com.ssafy.kkugi.domain.member.event.MemberWithdrawn;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 회원이 탈퇴하면 그 회원의 사진 인식과 사진 식사는 회원 ID를 지워 비식별화하고, 그 밖의 식사는 지운다(REQ-NF-09, Q-NF-04, ADR-0008). 탈퇴가
 * 커밋된 뒤에만 받으므로 롤백된 탈퇴에서는 아무것도 바꾸지 않는다. 같은 이벤트를 두 번 받아도 결과가 같다.
 *
 * <p>실패하면 회원 ID와 함께 오류 로그를 남기고 다시 던지지 않는다. 탈퇴는 이미 커밋되어 되돌릴 수 없다. 남은 행은 매일 도는 정리 작업({@code
 * MealWithdrawalCleanupScheduler}, S15P31E101-290)이 다시 처리한다. 재시도는 공통 이벤트 인프라가 생기면 붙인다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MealWithdrawalHandler {

    private final MealWithdrawalWriter writer;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(MemberWithdrawn event) {
        try {
            writer.forget(event.memberId());
        } catch (RuntimeException e) {
            log.error(
                    "탈퇴 뒤 식사 데이터 정리에 실패했다. 사진 인식·식사에 회원 ID가 남아 있다. memberId={}",
                    event.memberId(),
                    e);
        }
    }
}

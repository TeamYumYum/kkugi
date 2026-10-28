package com.ssafy.kkugi.domain.coaching.event;

import com.ssafy.kkugi.domain.coaching.application.CoachingPlanService;
import com.ssafy.kkugi.domain.member.event.MemberProfileChanged;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 회원이 건강 목표나 신체 정보를 고치면 열린 코칭 계획에 재계산 대기를 켠다(REQ-COACH-17, Q-COACH-16, ADR-0008). 프로필 수정이 커밋된 뒤에만
 * 받는다. 같은 이벤트가 두 번 와도 대기 시각만 다시 적힌다.
 *
 * <p>실패하면 회원 ID와 함께 오류 로그만 남긴다. 프로필 저장은 이미 커밋되었고, 회원은 안내 없이도 다음 재조정 때 바뀐 프로필을 반영받는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CoachingPlanRecalcHandler {

    private final CoachingPlanService planService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(MemberProfileChanged event) {
        try {
            planService.requestRecalc(event.memberId());
        } catch (RuntimeException e) {
            log.error("프로필 변경 뒤 재계산 대기를 켜지 못했다. memberId={}", event.memberId(), e);
        }
    }
}

package com.ssafy.kkugi.domain.coaching.event;

import com.ssafy.kkugi.domain.coaching.application.CoachingPlanService;
import com.ssafy.kkugi.domain.member.event.MemberOnboarded;
import com.ssafy.kkugi.global.config.AsyncEventConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 회원이 온보딩을 마치면 코칭 계획을 만든다(REQ-COACH-01, ADR-0008). 온보딩이 커밋된 뒤에만 받는다. 같은 이벤트가 두 번 와도 열린 계획은 하나다.
 *
 * <p>이벤트 전용 실행기에서 비동기로 처리한다(S15P31E101-156). 온보딩의 연결을 쥔 채 두 번째 연결을 기다리지 않게 하기 위해서다. 다시 만드는 경로가 있어
 * 재시도는 두지 않는다.
 *
 * <p>실패하면 회원 ID와 함께 오류 로그만 남긴다. 온보딩은 이미 커밋되었고, 그 회원이 하루 목표를 처음 조회할 때 계획이 만들어진다(플랜 D4).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CoachingPlanOnboardingHandler {

    private final CoachingPlanService planService;

    @Async(AsyncEventConfig.EVENT_EXECUTOR)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(MemberOnboarded event) {
        try {
            planService.ensurePlan(event.memberId());
        } catch (RuntimeException e) {
            log.error(
                    "온보딩 뒤 코칭 계획 생성에 실패했다. 하루 목표를 처음 조회할 때 다시 만든다. memberId={}",
                    event.memberId(),
                    e);
        }
    }
}

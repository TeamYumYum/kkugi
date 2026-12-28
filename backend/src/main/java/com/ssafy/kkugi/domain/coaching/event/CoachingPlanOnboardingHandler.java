package com.ssafy.kkugi.domain.coaching.event;

import com.ssafy.kkugi.domain.coaching.application.CoachingPlanService;
import com.ssafy.kkugi.domain.member.event.MemberOnboarded;
import com.ssafy.kkugi.global.event.DurableEventHandler;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 회원이 온보딩을 마치면 코칭 계획을 만든다(REQ-COACH-01, ADR-0008, ADR-0035). 온보딩이 커밋된 뒤에만 받는다. 같은 이벤트가 두 번 와도 열린
 * 계획은 하나다.
 *
 * <p>요청 스레드에서 돌지 않는다(ADR-0036). 예전에는 대기열이 차면 요청 스레드가 이 핸들러를 직접 돌렸고, 온보딩의 연결을 쥔 채 두 번째 연결을 기다려 연결 풀을
 * 모두 막았다.
 *
 * <p>실패하면 예외를 그대로 던져 다시 전달되게 한다. 그사이 회원이 하루 목표를 조회하면 그때 계획이 만들어진다(플랜 D4).
 */
@Component
@RequiredArgsConstructor
public class CoachingPlanOnboardingHandler {

    private final CoachingPlanService planService;

    /** {@code id}는 배포 뒤 바꾸지 않는다. 처리되지 않은 발행 기록과 Kafka consumer group이 이 값을 쓴다. */
    @DurableEventHandler(id = "coaching.create-plan-on-member-onboarded")
    public void on(MemberOnboarded event) {
        planService.ensurePlan(event.memberId());
    }
}

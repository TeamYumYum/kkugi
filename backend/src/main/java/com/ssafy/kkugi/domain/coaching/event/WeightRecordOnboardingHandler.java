package com.ssafy.kkugi.domain.coaching.event;

import com.ssafy.kkugi.domain.coaching.application.StartWeightService;
import com.ssafy.kkugi.domain.member.event.MemberOnboarded;
import com.ssafy.kkugi.global.event.DurableEventHandler;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 회원이 온보딩을 마치면 시작 체중을 첫 체중 기록으로 남긴다(S15P31E101-230, ADR-0008, ADR-0035). 온보딩이 커밋된 뒤에만 받는다. 코칭 계획
 * 핸들러와 나눠 두어 한쪽 실패가 다른 쪽을 막지 않는다.
 *
 * <p>요청 스레드에서 돌지 않는다(ADR-0036). 이유는 {@link CoachingPlanOnboardingHandler}와 같다.
 *
 * <p>기록 날짜는 이벤트에 담긴 온보딩 날짜다. 처리하는 날짜를 쓰면 다음 날 다시 전달되었을 때 시작 체중이 두 번 남는다.
 *
 * <p>실패하면 예외를 그대로 던져 다시 전달되게 한다. 그사이 최신 체중 조회는 시작 체중으로 대신한다.
 */
@Component
@RequiredArgsConstructor
public class WeightRecordOnboardingHandler {

    private final StartWeightService startWeightService;

    /** {@code id}는 배포 뒤 바꾸지 않는다. 처리되지 않은 발행 기록과 Kafka consumer group이 이 값을 쓴다. */
    @DurableEventHandler(id = "coaching.record-start-weight-on-member-onboarded")
    public void on(MemberOnboarded event) {
        startWeightService.recordStartWeight(event.memberId(), event.onboardedOn());
    }
}

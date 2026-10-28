package com.ssafy.kkugi.domain.coaching.event;

import com.ssafy.kkugi.domain.coaching.application.StartWeightService;
import com.ssafy.kkugi.domain.member.event.MemberOnboarded;
import com.ssafy.kkugi.global.config.AsyncEventConfig;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 회원이 온보딩을 마치면 시작 체중을 첫 체중 기록으로 남긴다(S15P31E101-230, ADR-0008). 온보딩이 커밋된 뒤에만 받는다. 같은 이벤트가 두 번 와도 그날
 * 기록은 하나다. 코칭 계획 핸들러와 나눠 두어 한쪽 실패가 다른 쪽을 막지 않는다.
 *
 * <p>이벤트 전용 실행기에서 비동기로 처리한다(S15P31E101-156). 온보딩의 연결을 쥔 채 두 번째 연결을 기다리지 않게 하기 위해서다. 기록이 없어도 보이는
 * 몸무게가 같아 재시도는 두지 않는다. 기록 날짜는 처리하는 시점의 날짜라 자정 직전에 대기열이 밀리면 하루 늦어질 수 있다(알려진 한계).
 *
 * <p>실패하면 회원 ID와 함께 오류 로그만 남긴다. 기록이 없어도 최신 체중 조회가 시작 체중으로 대신하므로 회원에게 보이는 몸무게는 같다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WeightRecordOnboardingHandler {

    private final StartWeightService startWeightService;

    @Async(AsyncEventConfig.EVENT_EXECUTOR)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(MemberOnboarded event) {
        try {
            startWeightService.recordStartWeight(event.memberId());
        } catch (RuntimeException e) {
            log.error(
                    "온보딩 뒤 시작 체중 기록에 실패했다. 최신 체중 조회는 시작 체중으로 대신한다. memberId={}",
                    event.memberId(),
                    e);
        }
    }
}

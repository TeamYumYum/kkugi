package com.ssafy.kkugi.domain.growth.event;

import com.ssafy.kkugi.domain.coaching.event.DailyGoalJudged;
import com.ssafy.kkugi.domain.growth.application.GrowthService;
import com.ssafy.kkugi.global.config.AsyncEventConfig;
import com.ssafy.kkugi.global.event.EventRetry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Coaching의 하루 목표 판정 결과를 식단 스트릭에 반영한다(REQ-GROWTH-06, REQ-COACH-11, ADR-0015). 판정이 커밋된 뒤에만 받는다. 같은
 * 날짜가 다시 오면 Growth가 무시한다(모델 문서 규칙 7).
 *
 * <p>이벤트 전용 실행기에서 비동기로 처리한다(S15P31E101-156). 판정 트랜잭션의 연결을 쥔 채 두 번째 연결을 기다리지 않게 하기 위해서다. 교착처럼 빨리 끝나는
 * 잠금 실패는 {@link EventRetry}로 다시 시도한다(잠금 대기 시간 초과는 제외).
 *
 * <p>그래도 반영에 실패하면 회원 ID·날짜와 함께 오류 로그를 남기고 다시 던지지 않는다. 판정은 이미 커밋되었고 Coaching은 같은 날짜를 다시 발행하지 않으므로, 그
 * 날의 스트릭 반영이 빠진 채 남는 것은 알려진 한계다(플랜 S15P31E101-167 D3). 판정 결과는 Coaching {@code daily_goal}에 남아 있어
 * 로그의 회원·날짜로 보정할 수 있다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DailyGoalJudgedHandler {

    private final GrowthService growthService;
    private final EventRetry retry;

    @Async(AsyncEventConfig.EVENT_EXECUTOR)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(DailyGoalJudged event) {
        try {
            retry.run(
                    "DailyGoalJudgedHandler",
                    () ->
                            growthService.applyDailyResult(
                                    event.memberId(), event.goalDate(), event.achieved()));
        } catch (RuntimeException e) {
            log.error(
                    "하루 판정 결과를 스트릭에 반영하지 못했다. memberId={}, goalDate={}, achieved={}",
                    event.memberId(),
                    event.goalDate(),
                    event.achieved(),
                    e);
        }
    }
}

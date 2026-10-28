package com.ssafy.kkugi.domain.growth.event;

import com.ssafy.kkugi.domain.coaching.event.WeeklyWorkoutGoalJudged;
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
 * Coaching의 주간 운동 목표 판정 결과를 운동 스트릭에 반영한다(REQ-GROWTH-13, REQ-COACH-16, ADR-0015, S15P31E101-259 D8).
 * 판정이 커밋된 뒤에만 받는다. 같은 주가 다시 오면 Growth가 무시한다(모델 문서 규칙 7).
 *
 * <p>이벤트 전용 실행기에서 비동기로 처리한다(S15P31E101-156). 동기로 돌면 운동 저장 요청이 저장·판정·스트릭 반영의 연결을 최대 3개 겹쳐 쥐어, 풀보다 훨씬
 * 적은 동시 저장에서도 막힌다. 교착처럼 빨리 끝나는 잠금 실패는 {@link EventRetry}로 다시 시도한다(잠금 대기 시간 초과는 제외).
 *
 * <p>그래도 반영에 실패하면 회원 ID·주와 함께 오류 로그를 남기고 다시 던지지 않는다. 판정은 이미 커밋되었고 Coaching은 같은 주를 다시 발행하지 않으므로, 그
 * 주의 스트릭 반영이 빠진 채 남는 것은 알려진 한계다(하루 판정 핸들러와 같다). 판정 결과는 Coaching {@code weekly_workout_judgment}에 남아
 * 있어 로그의 회원·주로 보정할 수 있다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WeeklyWorkoutGoalJudgedHandler {

    private final GrowthService growthService;
    private final EventRetry retry;

    @Async(AsyncEventConfig.EVENT_EXECUTOR)
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(WeeklyWorkoutGoalJudged event) {
        try {
            retry.run(
                    "WeeklyWorkoutGoalJudgedHandler",
                    () ->
                            growthService.applyWeeklyResult(
                                    event.memberId(), event.weekStartDate(), event.achieved()));
        } catch (RuntimeException e) {
            log.error(
                    "주간 판정 결과를 운동 스트릭에 반영하지 못했다. memberId={}, weekStartDate={}, achieved={}",
                    event.memberId(),
                    event.weekStartDate(),
                    event.achieved(),
                    e);
        }
    }
}

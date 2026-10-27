package com.ssafy.kkugi.domain.coaching.event;

import com.ssafy.kkugi.domain.coaching.application.WeeklyWorkoutJudgmentService;
import com.ssafy.kkugi.domain.workout.event.WorkoutSessionCompleted;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 운동 기록이 처음 저장되면 그 운동이 끝난 주의 주간 운동 목표를 바로 판정한다(REQ-COACH-16, 정책 1장 7, S15P31E101-259 D5). 저장이 커밋된
 * 뒤에만 받는다. 같은 주가 이미 판정되었으면 아무것도 하지 않으므로 여러 번 받아도 결과가 같다.
 *
 * <p>판정이 실패하면 회원·세션과 함께 오류 로그만 남기고 다시 던지지 않는다(D9). 운동 기록은 이미 커밋되었고, 그 주는 주 마감 판정이 서버 처음 저장 시각으로 다시
 * 센다. 그래서 즉시 달성이 늦어질 수는 있어도 빠지지는 않는다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class WorkoutSessionCompletedHandler {

    private final WeeklyWorkoutJudgmentService judgmentService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(WorkoutSessionCompleted event) {
        try {
            judgmentService.judgeAfterWorkout(event.memberId(), event.endedAt());
        } catch (RuntimeException e) {
            log.error(
                    "운동 저장 뒤 주간 운동 판정에 실패했다. 주 마감 때 다시 센다. memberId={}, sessionId={}",
                    event.memberId(),
                    event.sessionId(),
                    e);
        }
    }
}

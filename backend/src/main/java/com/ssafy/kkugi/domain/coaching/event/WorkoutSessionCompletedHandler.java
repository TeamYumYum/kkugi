package com.ssafy.kkugi.domain.coaching.event;

import com.ssafy.kkugi.domain.coaching.application.WeeklyWorkoutJudgmentService;
import com.ssafy.kkugi.domain.workout.event.WorkoutSessionCompleted;
import com.ssafy.kkugi.global.event.DurableEventHandler;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 운동 기록이 처음 저장되면 그 운동이 끝난 주의 주간 운동 목표를 바로 판정한다(REQ-COACH-16, 정책 1장 7, S15P31E101-259 D5, ADR-0035).
 * 저장이 커밋된 뒤에만 받는다. 같은 주가 이미 판정되었으면 아무것도 하지 않으므로 여러 번 받아도 결과가 같다.
 *
 * <p>요청 스레드에서 돌지 않는다(ADR-0039). 요청 스레드가 돌리면 운동 저장의 연결을 쥔 채 판정 연결을 기다린다. 판정 주는 이벤트의 종료 시각으로 정하므로 처리가
 * 늦어져도 같은 주를 본다(정책 W13).
 *
 * <p>실패하면 예외를 그대로 던져 다시 전달되게 한다. 끝내 실패해도 그 주는 주 마감 판정이 서버 처음 저장 시각으로 다시 센다.
 */
@Component
@RequiredArgsConstructor
public class WorkoutSessionCompletedHandler {

    private final WeeklyWorkoutJudgmentService judgmentService;

    /** {@code id}는 배포 뒤 바꾸지 않는다. 처리되지 않은 발행 기록이 이 값으로 핸들러를 찾는다. */
    @DurableEventHandler(id = "coaching.judge-week-on-workout-completed")
    public void on(WorkoutSessionCompleted event) {
        judgmentService.judgeAfterWorkout(event.memberId(), event.endedAt());
    }
}

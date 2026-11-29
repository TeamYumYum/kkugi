package com.ssafy.kkugi.domain.growth.event;

import com.ssafy.kkugi.domain.coaching.event.WeeklyWorkoutGoalJudged;
import com.ssafy.kkugi.domain.growth.application.GrowthService;
import com.ssafy.kkugi.global.event.DurableEventHandler;
import com.ssafy.kkugi.global.event.EventRetry;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Coaching의 주간 운동 목표 판정 결과를 운동 스트릭에 반영한다(REQ-GROWTH-13, REQ-COACH-16, ADR-0015, ADR-0035,
 * S15P31E101-259 D8). 판정과 발행 기록이 함께 커밋된 뒤에만 받는다. 서버가 꺼지거나 반영이 실패해도 발행 기록이 남아 다시
 * 전달된다(S15P31E101-815).
 *
 * <p>이벤트 전용 실행기에서 돈다. 실행 스레드와 처리됨 표시는 발행 기록 장치가 맡으므로 {@code @Async}와
 * {@code @TransactionalEventListener}를 붙이지 않는다. 교착처럼 빨리 끝나는 잠금 실패는 {@link EventRetry}로 다시 시도한다(잠금
 * 대기 시간 초과는 제외). 그래서 교착 한 번에 발행 기록의 시도 횟수를 쓰고 5초를 기다리지 않는다(플랜 S15P31E101-814 D4).
 *
 * <p><b>예외를 던져야 다시 전달된다.</b> 그래서 예외를 잡지 않는다. 예외를 잡아 로그만 남기면 정상 종료로 보아 처리됨이 되고, Coaching은 같은 주를 다시
 * 발행하지 않으므로 그 주의 스트릭 반영이 빠진 채 남는다(S15P31E101-792 플랜 D3). 탈퇴한 회원처럼 다시 해도 소용없는 경우는 서비스가 반영 없이 정상으로
 * 끝낸다.
 *
 * <p>같은 이벤트가 두 번 올 수 있고 이벤트 사이의 순서는 보장되지 않는다. 같은 주가 다시 오면 Growth가 무시하므로 스트릭, 마일스톤 뱃지와 뱃지 알림이 두 번
 * 반영되지 않는다. 늦게 온 미달성도 문의 복구를 덮지 못한다. 스트릭은 판정 이력 전체로 다시 센다(모델 문서 규칙 5·7·8).
 *
 * <p>즉시 판정은 이벤트 스레드에서 돈다. 그래서 대기열이 찼거나 종료 중이면 이 핸들러가 판정의 커밋 뒤 콜백 안에서 바로 돌 수 있다. 이때도 Growth 반영은 새
 * 트랜잭션에서 커밋된다. 처리됨 표시는 남지 않으므로 릴레이가 한 번 더 전달하고, 위의 멱등이 중복 반영을 막는다(플랜 S15P31E101-815 D6).
 *
 * <p><b>{@code id}는 배포 뒤 바꾸지 않는다.</b> 처리되지 않은 발행 기록이 {@code id}로 핸들러를 찾기 때문이다. 이름을 바꿔야 하면 새 {@code
 * id}의 핸들러를 더하고, 옛 핸들러의 기록이 모두 처리된 뒤에 지운다(792 플랜 D2).
 */
@Component
@RequiredArgsConstructor
public class WeeklyWorkoutGoalJudgedHandler {

    private final GrowthService growthService;
    private final EventRetry retry;

    @DurableEventHandler(id = "growth.streak-on-weekly-workout-goal-judged")
    public void on(WeeklyWorkoutGoalJudged event) {
        retry.run(
                "WeeklyWorkoutGoalJudgedHandler",
                () ->
                        growthService.applyWeeklyResult(
                                event.memberId(), event.weekStartDate(), event.achieved()));
    }
}

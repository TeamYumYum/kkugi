package com.ssafy.kkugi.domain.growth.event;

import com.ssafy.kkugi.domain.growth.application.RecordBadgeAwardService;
import com.ssafy.kkugi.domain.meal.event.MealChanged;
import com.ssafy.kkugi.domain.meal.event.MealRecorded;
import com.ssafy.kkugi.domain.workout.event.WorkoutSessionCompleted;
import com.ssafy.kkugi.global.event.DurableEventHandler;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 식사와 운동 기록이 커밋되면 그 분류의 첫 기록 뱃지와 누적 뱃지를 준다(REQ-GROWTH-08, ADR-0008, ADR-0035, 플랜 S15P31E101-790
 * D7). 기록 저장과 발행 기록이 함께 커밋된 뒤에만 받는다. 서버가 꺼지거나 지급이 실패해도 발행 기록이 남아 다시 전달된다.
 *
 * <p>이벤트 전용 실행기에서 돈다. 실행 스레드와 처리됨 표시는 발행 기록 장치가 맡으므로 {@code @Async}와
 * {@code @TransactionalEventListener}를 붙이지 않는다. 여기서 트랜잭션을 열지 않고 {@link RecordBadgeAwardService}를 한
 * 번 부르기만 한다.
 *
 * <p><b>예외를 던져야 다시 전달된다.</b> 그래서 다른 Growth 핸들러와 달리 예외를 잡지 않는다. 예외를 잡아 로그만 남기면 정상 종료로 보아 처리됨이 되고, 그
 * 지급은 다시 시도되지 않는다(S15P31E101-792 플랜 D3). 탈퇴한 회원처럼 다시 해도 소용없는 경우는 서비스가 지급 없이 정상으로 끝낸다(플랜 D11).
 *
 * <p>같은 이벤트가 두 번 올 수 있고 이벤트 사이의 순서는 보장되지 않는다. 이벤트 본문은 회원과 분류를 고르는 데만 쓰고, 지급 여부는 서비스가 지금 DB 상태로
 * 판단한다. 이미 받은 뱃지는 다시 주지 않는다.
 *
 * <p><b>{@code id}는 배포 뒤 바꾸지 않는다.</b> 처리되지 않은 발행 기록이 {@code id}로 핸들러를 찾기 때문이다. 이름을 바꿔야 하면 새 {@code
 * id}의 핸들러를 더하고, 옛 핸들러의 기록이 모두 처리된 뒤에 지운다(792 플랜 D2).
 */
@Component
@RequiredArgsConstructor
public class RecordBadgeAwardHandler {

    private static final String DIET = "DIET";
    private static final String WORKOUT = "WORKOUT";

    private final RecordBadgeAwardService recordBadgeAwardService;

    @DurableEventHandler(id = "growth.badge-award-on-meal-recorded")
    public void on(MealRecorded event) {
        recordBadgeAwardService.awardAfterRecord(event.memberId(), DIET);
    }

    /** 식사 수정과 높은 저장 순번의 재전송은 누적 단백질을 바꾼다(플랜 D10). */
    @DurableEventHandler(id = "growth.badge-award-on-meal-changed")
    public void on(MealChanged event) {
        recordBadgeAwardService.awardAfterRecord(event.memberId(), DIET);
    }

    @DurableEventHandler(id = "growth.badge-award-on-workout-completed")
    public void on(WorkoutSessionCompleted event) {
        recordBadgeAwardService.awardAfterRecord(event.memberId(), WORKOUT);
    }
}

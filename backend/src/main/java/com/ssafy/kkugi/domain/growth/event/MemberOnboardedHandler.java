package com.ssafy.kkugi.domain.growth.event;

import com.ssafy.kkugi.domain.growth.application.GrowthService;
import com.ssafy.kkugi.domain.member.event.MemberOnboarded;
import com.ssafy.kkugi.global.event.DurableEventHandler;
import com.ssafy.kkugi.global.event.EventRetry;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 회원이 온보딩을 마치면 꾸기를 시작한다(REQ-GROWTH-01, ADR-0008, ADR-0035). 온보딩과 발행 기록이 함께 커밋된 뒤에만 받으므로 롤백된 온보딩에서는
 * 시작하지 않는다. 서버가 꺼지거나 시작이 실패해도 발행 기록이 남아 다시 전달된다(S15P31E101-816).
 *
 * <p>이벤트 전용 실행기에서 돈다. 실행 스레드와 처리됨 표시는 발행 기록 장치가 맡으므로 {@code @Async}와
 * {@code @TransactionalEventListener}를 붙이지 않는다. 온보딩은 요청 스레드가 커밋하므로, 대기열이 찼거나 종료 중이면 요청 스레드는 이 핸들러를
 * 부르지 않고 릴레이가 나중에 전달한다(플랜 S15P31E101-816 D8). 교착처럼 빨리 끝나는 잠금 실패는 {@link EventRetry}로 다시 시도한다(잠금 대기
 * 시간 초과는 제외). 그래서 교착 한 번에 발행 기록의 시도 횟수를 쓰고 5초를 기다리지 않는다.
 *
 * <p>시작일은 이벤트에 담긴 온보딩 날짜다. 처리하는 날짜를 쓰면 늦게 전달된 만큼 성장 화면의 시작일과 길 범위가 밀리고, 뱃지 소급 확인({@code
 * BadgeAwarder.eligible})에서 그 전의 첫 기록이 빠진다(D1). 평소의 첫 기록 뱃지는 시작일을 보지 않는다.
 *
 * <p><b>예외를 던져야 다시 전달된다.</b> 그래서 예외를 잡지 않는다. 예외를 잡아 로그만 남기면 정상 종료로 보아 처리됨이 되고, 온보딩은 다시 발행되지 않으므로 그
 * 회원의 성장 기록이 빠진 채 남는다(S15P31E101-792 플랜 D3). 탈퇴한 회원처럼 다시 해도 소용없는 경우는 서비스가 쓰지 않고 정상으로 끝낸다.
 *
 * <p>같은 이벤트가 두 번 올 수 있다. 회원별 잠금 안에서 성장 기록이 이미 있으면 바꾸지 않으므로 시작일과 스트릭이 되돌아가지 않고, 보관된 판정으로 받는 마일스톤 뱃지와
 * 알림도 한 번이다(모델 문서 규칙 1, D6).
 *
 * <p><b>{@code id}는 배포 뒤 바꾸지 않는다.</b> 처리되지 않은 발행 기록이 {@code id}로 핸들러를 찾기 때문이다. 이름을 바꿔야 하면 새 {@code
 * id}의 핸들러를 더하고, 옛 핸들러의 기록이 모두 처리된 뒤에 지운다(792 플랜 D2).
 */
@Component
@RequiredArgsConstructor
public class MemberOnboardedHandler {

    private final GrowthService growthService;
    private final EventRetry retry;

    @DurableEventHandler(id = "growth.start-on-member-onboarded")
    public void on(MemberOnboarded event) {
        retry.run(
                "MemberOnboardedHandler",
                () -> growthService.start(event.memberId(), event.onboardedOn()));
    }
}

package com.ssafy.kkugi.domain.workout.event;

import com.ssafy.kkugi.domain.payment.event.PaymentCompleted;
import com.ssafy.kkugi.domain.workout.application.AiRoutinePassService;
import com.ssafy.kkugi.global.event.DurableEventHandler;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 결제가 확정되면 AI 루틴 추천 이용권을 준다(ADR-0038, ADR-0035). 발행 기록이 결제 원장과 함께 커밋되므로 서버가 꺼져도 지급이 사라지지 않는다. 같은
 * 이벤트가 두 번 와도 주문 ID로 한 번만 준다.
 *
 * <p>예외를 잡지 않는다. 잡으면 처리된 것으로 보아 다시 전달되지 않는다. {@code id}는 배포 뒤 바꾸지 않는다.
 */
@Component
@RequiredArgsConstructor
public class AiRoutinePassGrantHandler {

    /** Payment의 상품 코드 가운데 이 컨텍스트가 지급하는 것. */
    static final String AI_ROUTINE_5 = "AI_ROUTINE_5";

    private final AiRoutinePassService passes;

    @DurableEventHandler(id = "workout.ai-routine-pass-grant-on-payment-completed")
    public void on(PaymentCompleted event) {
        if (AI_ROUTINE_5.equals(event.productCode())) {
            passes.grant(event.memberId(), event.orderId(), event.quantity());
        }
    }
}

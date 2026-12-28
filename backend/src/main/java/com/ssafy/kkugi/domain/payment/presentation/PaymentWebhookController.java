package com.ssafy.kkugi.domain.payment.presentation;

import com.ssafy.kkugi.domain.payment.application.PaymentWebhookService;
import io.swagger.v3.oas.annotations.Hidden;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * 토스페이먼츠가 부르는 웹훅(ADR-0038). 로그인 없이 열려 있고 서명이 출처를 증명한다. 클라이언트가 부르지 않으므로 API 계약에 넣지 않는다. 10초 안에 200을
 * 주지 않으면 토스가 다시 보낸다.
 */
@Hidden
@RestController
@RequiredArgsConstructor
public class PaymentWebhookController {
    private final PaymentWebhookService webhooks;

    @PostMapping("/api/v1/payments/webhooks/toss")
    public void receive(
            @RequestBody byte[] body,
            @RequestHeader(name = "tosspayments-webhook-signature", required = false)
                    String signature,
            @RequestHeader(name = "tosspayments-webhook-transmission-time", required = false)
                    String transmissionTime) {
        webhooks.receive(body, signature, transmissionTime);
    }
}

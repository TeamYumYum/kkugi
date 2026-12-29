package com.ssafy.kkugi.infrastructure.payment;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.payment.application.PaymentWebhookVerifier.Notice;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/**
 * 결제 플랜 T10의 서명 부분. 기대 서명은 이 코드가 아니라 {@code openssl dgst -sha256 -hmac}으로 만든 값이다. 같은 코드로 만들고 검증하면
 * 규격을 잘못 읽어도 통과하기 때문이다.
 */
class TossWebhookVerifierTest {
    private static final String KEY =
            "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef";
    private static final String TIME = "2026-12-28T15:00:00+09:00";
    private static final byte[] BODY =
            "{\"eventType\":\"PAYMENT_STATUS_CHANGED\",\"data\":{\"orderId\":\"KK-1\",\"status\":\"DONE\"}}"
                    .getBytes(StandardCharsets.UTF_8);
    private static final String SIGNATURE = "6Ej/pncAvHbiR//ZDWctyakNho6XLNCfbWf/jNzQrPQ=";

    @Test
    void 서명이_맞으면_주문번호를_준다() {
        assertThat(at("2026-12-28T06:00:10Z").verify(BODY, "v1:" + SIGNATURE, TIME))
                .contains(new Notice("KK-1"));
    }

    @Test
    void 키를_바꾸는_동안_여러_서명_가운데_하나만_맞아도_된다() {
        assertThat(at("2026-12-28T06:00:10Z").verify(BODY, "v1:AAAA,v1:!!, v1:" + SIGNATURE, TIME))
                .isPresent();
    }

    @Test
    void 본문_서명_시각_키_가운데_하나라도_틀리면_거부한다() {
        TossWebhookVerifier verifier = at("2026-12-28T06:00:10Z");
        byte[] changed =
                new String(BODY, StandardCharsets.UTF_8)
                        .replace("KK-1", "KK-2")
                        .getBytes(StandardCharsets.UTF_8);

        assertThat(verifier.verify(changed, "v1:" + SIGNATURE, TIME)).isEmpty();
        assertThat(verifier.verify(BODY, SIGNATURE, TIME)).isEmpty();
        assertThat(verifier.verify(BODY, null, TIME)).isEmpty();
        assertThat(verifier.verify(BODY, "v1:" + SIGNATURE, null)).isEmpty();
        assertThat(verifier.verify(BODY, "v1:" + SIGNATURE, "어제")).isEmpty();
        assertThat(verifier.verify(BODY, "v1:" + SIGNATURE, "2026-12-28T15:00:01+09:00")).isEmpty();
        assertThat(
                        new TossWebhookVerifier("", clock("2026-12-28T06:00:10Z"))
                                .verify(BODY, "v1:" + SIGNATURE, TIME))
                .isEmpty();
    }

    @Test
    void 전송_시각이_5분_넘게_어긋나면_재생으로_보고_거부한다() {
        assertThat(at("2026-12-28T06:05:00Z").verify(BODY, "v1:" + SIGNATURE, TIME)).isPresent();
        assertThat(at("2026-12-28T06:05:01Z").verify(BODY, "v1:" + SIGNATURE, TIME)).isEmpty();
        assertThat(at("2026-12-28T05:54:59Z").verify(BODY, "v1:" + SIGNATURE, TIME)).isEmpty();
    }

    @Test
    void 쓰지_않는_이벤트는_주문번호_없이_받는다() {
        byte[] body = "{\"eventType\":\"METHOD_UPDATED\"}".getBytes(StandardCharsets.UTF_8);

        Optional<Notice> notice =
                at("2026-12-28T06:00:10Z")
                        .verify(body, "v1:GjBaNNc63rwhlD08t+9gH1AUlZqvIQ33ukvsFS4AVzA=", TIME);

        assertThat(notice).contains(new Notice(null));
    }

    private static TossWebhookVerifier at(String now) {
        return new TossWebhookVerifier(KEY, clock(now));
    }

    private static Clock clock(String now) {
        return Clock.fixed(Instant.parse(now), ZoneOffset.UTC);
    }
}

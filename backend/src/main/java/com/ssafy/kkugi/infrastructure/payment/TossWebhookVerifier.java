package com.ssafy.kkugi.infrastructure.payment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ssafy.kkugi.domain.payment.application.PaymentWebhookVerifier;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.Optional;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * 토스페이먼츠 웹훅 서명 검증(ADR-0038). {@code 본문:전송시각}을 보안 키로 HMAC-SHA256 해싱한 값이 헤더의 {@code v1:} 서명 가운데 하나와
 * 같아야 한다. 키를 바꾸는 동안 서명이 둘 이상 올 수 있다. 전송 시각이 5분 넘게 어긋나면 재생 공격으로 보고 거부한다.
 */
class TossWebhookVerifier implements PaymentWebhookVerifier {
    static final Duration TOLERANCE = Duration.ofMinutes(5);
    private static final String ALGORITHM = "HmacSHA256";
    private static final String SCHEME = "v1:";
    private static final ObjectMapper JSON = new ObjectMapper();

    private final String securityKey;
    private final Clock clock;

    TossWebhookVerifier(String securityKey, Clock clock) {
        this.securityKey = securityKey;
        this.clock = clock;
    }

    @Override
    public Optional<Notice> verify(byte[] body, String signatureHeader, String transmissionTime) {
        if (securityKey.isBlank()
                || body == null
                || signatureHeader == null
                || transmissionTime == null
                || !isRecent(transmissionTime)
                || !isSigned(body, signatureHeader, transmissionTime)) {
            return Optional.empty();
        }
        try {
            JsonNode node = JSON.readTree(body);
            JsonNode orderId = node.path("data").path("orderId");
            boolean used = "PAYMENT_STATUS_CHANGED".equals(node.path("eventType").asText());
            return Optional.of(new Notice(used && orderId.isTextual() ? orderId.asText() : null));
        } catch (IOException e) {
            return Optional.empty();
        }
    }

    private boolean isRecent(String transmissionTime) {
        try {
            Duration gap =
                    Duration.between(
                            OffsetDateTime.parse(transmissionTime).toInstant(), clock.instant());
            return gap.abs().compareTo(TOLERANCE) <= 0;
        } catch (DateTimeException e) {
            return false;
        }
    }

    private boolean isSigned(byte[] body, String signatureHeader, String transmissionTime) {
        byte[] expected = hmac(body, transmissionTime);
        for (String part : signatureHeader.split(",")) {
            String signature = part.trim();
            if (!signature.startsWith(SCHEME)) {
                continue;
            }
            try {
                byte[] actual = Base64.getDecoder().decode(signature.substring(SCHEME.length()));
                if (MessageDigest.isEqual(expected, actual)) {
                    return true;
                }
            } catch (IllegalArgumentException e) {
                // base64가 아닌 서명이다. 다음 서명을 본다
            }
        }
        return false;
    }

    private byte[] hmac(byte[] body, String transmissionTime) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(new SecretKeySpec(securityKey.getBytes(StandardCharsets.UTF_8), ALGORITHM));
            mac.update(body);
            mac.update((byte) ':');
            return mac.doFinal(transmissionTime.getBytes(StandardCharsets.UTF_8));
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("웹훅 서명을 계산하지 못했다", e);
        }
    }
}

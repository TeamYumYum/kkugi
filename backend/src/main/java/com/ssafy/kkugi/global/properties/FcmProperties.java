package com.ssafy.kkugi.global.properties;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * FCM 알림 발송 설정 {@code kkugi.fcm.*}(ADR-0030 결정 4, S15P31E101-362).
 *
 * <p>서비스 계정 키는 Secret이다. 값과 디코딩한 내용을 로그·오류 메시지·지표에 남기지 않으므로 {@link #toString()}도 값을 가린다.
 *
 * @param serviceAccountJsonBase64 FCM 발송 전용 서비스 계정 키 JSON을 base64로 바꾼 값. 비어 있으면 알림을 보내지 않는다
 * @param testSendEnabled 로그인한 회원 자기 폰으로 시험 알림을 보내는 경로를 켠다. 평소에 끄고 수신을 확인하는 동안만 켜고 바로 끈다(배포 Runbook
 *     FCM 절)
 */
@ConfigurationProperties(prefix = "kkugi.fcm")
public record FcmProperties(
        @DefaultValue("") String serviceAccountJsonBase64,
        @DefaultValue("false") boolean testSendEnabled) {

    public boolean hasServiceAccount() {
        return serviceAccountJsonBase64 != null && !serviceAccountJsonBase64.isBlank();
    }

    @Override
    public String toString() {
        return "FcmProperties[serviceAccountJsonBase64="
                + (hasServiceAccount() ? "(가림)" : "(없음)")
                + ", testSendEnabled="
                + testSendEnabled
                + "]";
    }
}

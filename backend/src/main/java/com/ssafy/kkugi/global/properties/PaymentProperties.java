package com.ssafy.kkugi.global.properties;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 결제 설정 {@code kkugi.payment.*}(ADR-0038).
 *
 * @param mode 결제사. 기본은 {@code OFF}이고 결제를 받지 않는다
 * @param toss 토스페이먼츠 설정. {@code mode}가 {@code TOSS}일 때만 쓴다
 */
@ConfigurationProperties(prefix = "kkugi.payment")
public record PaymentProperties(@DefaultValue("OFF") Mode mode, @DefaultValue Toss toss) {

    public enum Mode {
        /** 결제를 받지 않는다. */
        OFF,
        /** 로컬 개발용 가짜 결제사. local 프로필에서만 뜬다. */
        FAKE,
        /** 토스페이먼츠 테스트 상점. 테스트 키만 받는다. */
        TOSS
    }

    /**
     * @param baseUrl API 주소
     * @param clientKey 브라우저가 결제창을 여는 공개 키
     * @param secretKey 시크릿 키(Secret). 로그에 남기지 않는다
     * @param securityKey 웹훅 서명을 검증하는 보안 키(Secret). 비어 있으면 모든 웹훅을 거부한다
     * @param connectTimeout 연결 제한
     * @param confirmReadTimeout 승인 응답 제한. {@code PaymentSettlementService.IN_FLIGHT}(60초)보다 짧아야 한다
     * @param lookupReadTimeout 조회 응답 제한. 웹훅은 10초 안에 답해야 하므로 짧다
     * @param transactionsReadTimeout 거래 조회 응답 제한. 토스는 최대 60초가 걸린다고 안내한다
     */
    public record Toss(
            @DefaultValue("https://api.tosspayments.com") String baseUrl,
            @DefaultValue("") String clientKey,
            @DefaultValue("") String secretKey,
            @DefaultValue("") String securityKey,
            @DefaultValue("3s") Duration connectTimeout,
            @DefaultValue("30s") Duration confirmReadTimeout,
            @DefaultValue("5s") Duration lookupReadTimeout,
            @DefaultValue("65s") Duration transactionsReadTimeout) {

        /** 키를 가린다. record의 기본 문자열은 모든 값을 담기 때문이다. */
        @Override
        public String toString() {
            return "Toss[baseUrl=" + baseUrl + ", 키는 가림]";
        }
    }
}

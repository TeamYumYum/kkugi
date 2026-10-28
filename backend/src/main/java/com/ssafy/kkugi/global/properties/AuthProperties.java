package com.ssafy.kkugi.global.properties;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/**
 * 인증 설정 {@code kkugi.auth.*}(docs/design/auth.md 7장).
 *
 * <p>서명 키가 비어 있으면 바인딩 검증이, 32바이트보다 짧으면 {@code JwtConfig}의 키 생성이 실패해 기동이 멈춘다. 길이 검사를 바인딩 검증에 두지 않는
 * 이유는 Boot의 실패 분석기가 검증에 걸린 값을 로그에 그대로 찍기 때문이다(Secret 규칙 2장). Secret을 기본값으로 두지 않는다.
 *
 * @param jwtSecret HS256 서명 키. 환경 변수 {@code AUTH_JWT_SECRET}. 32바이트 이상
 * @param accessTtlMinutes 액세스 토큰 수명(분). 기본 30
 * @param refreshTtlDays 리프레시 토큰 수명(일). 기본 14. 재발급할 때마다 새로 시작한다(Q-MEMBER-03)
 * @param devLoginEnabled 개발용 이메일 로그인 엔드포인트 등록 여부. 기본 false
 * @param reviewLoginPassword Play 심사용 테스트 계정의 비밀번호. 환경 변수 {@code AUTH_REVIEW_LOGIN_PASSWORD}. 비어
 *     있으면 심사용 로그인이 꺼진다(docs/design/auth.md 5.7절). Secret이라 기본값을 두지 않는다
 */
@ConfigurationProperties(prefix = "kkugi.auth")
@Validated
public record AuthProperties(
        @NotBlank String jwtSecret,
        @DefaultValue("30") @Positive long accessTtlMinutes,
        @DefaultValue("14") @Positive long refreshTtlDays,
        @DefaultValue("false") boolean devLoginEnabled,
        String reviewLoginPassword) {

    public Duration accessTtl() {
        return Duration.ofMinutes(accessTtlMinutes);
    }

    public Duration refreshTtl() {
        return Duration.ofDays(refreshTtlDays);
    }

    /** 심사용 로그인이 켜졌는지. 비밀번호 설정이 비어 있지 않을 때만 켜진다. */
    public boolean reviewLoginEnabled() {
        return reviewLoginPassword != null && !reviewLoginPassword.isBlank();
    }

    /** Secret이 로그에 찍히지 않게 서명 키와 심사용 비밀번호를 가린다. */
    @Override
    public String toString() {
        return "AuthProperties[accessTtlMinutes=%d, refreshTtlDays=%d, devLoginEnabled=%s, reviewLoginEnabled=%s]"
                .formatted(accessTtlMinutes, refreshTtlDays, devLoginEnabled, reviewLoginEnabled());
    }
}

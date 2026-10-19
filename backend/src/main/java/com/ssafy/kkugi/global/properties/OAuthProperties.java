package com.ssafy.kkugi.global.properties;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * 소셜 로그인 확인 설정 {@code kkugi.oauth.*}(docs/design/auth.md 5.1절).
 *
 * <p>서버는 폰 SDK가 받은 provider 토큰을 provider에 다시 확인만 한다. 카카오는 사용자 정보 API, 구글은 ID 토큰 검증 엔드포인트다.
 *
 * @param connectTimeout provider 연결 타임아웃. 기본 3초
 * @param readTimeout provider 응답 타임아웃. 기본 5초. provider가 멈춰도 서버 스레드가 묶이지 않게 한다
 * @param kakao 카카오 설정
 * @param google 구글 설정
 */
@ConfigurationProperties(prefix = "kkugi.oauth")
public record OAuthProperties(
        @DefaultValue("3s") Duration connectTimeout,
        @DefaultValue("5s") Duration readTimeout,
        @DefaultValue Kakao kakao,
        @DefaultValue Google google) {

    /**
     * @param userInfoUri 사용자 정보 API. 사용자의 액세스 토큰을 Bearer로 보내면 회원 번호를 돌려준다
     */
    public record Kakao(@DefaultValue("https://kapi.kakao.com/v2/user/me") String userInfoUri) {}

    /**
     * @param tokenInfoUri ID 토큰 검증 엔드포인트
     * @param clientId 우리 앱의 OAuth 클라이언트 ID. ID 토큰의 {@code aud}가 이 값이어야 한다. 비어 있으면 구글 로그인을 거부한다
     */
    public record Google(
            @DefaultValue("https://oauth2.googleapis.com/tokeninfo") String tokenInfoUri,
            @DefaultValue("") String clientId) {}
}

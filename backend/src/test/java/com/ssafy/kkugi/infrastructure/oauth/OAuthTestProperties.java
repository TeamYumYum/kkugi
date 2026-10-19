package com.ssafy.kkugi.infrastructure.oauth;

import com.ssafy.kkugi.global.properties.OAuthProperties;
import java.time.Duration;

/** 검증기 단위 테스트용 설정 값. provider 주소는 실제 도메인이 아니다. */
final class OAuthTestProperties {

    static final String KAKAO_USER_INFO_URI = "https://kapi.kakao.test/v2/user/me";
    static final String GOOGLE_TOKEN_INFO_URI = "https://oauth2.google.test/tokeninfo";

    private OAuthTestProperties() {}

    static OAuthProperties with(String googleClientId) {
        return new OAuthProperties(
                Duration.ofSeconds(3),
                Duration.ofSeconds(5),
                new OAuthProperties.Kakao(KAKAO_USER_INFO_URI),
                new OAuthProperties.Google(GOOGLE_TOKEN_INFO_URI, googleClientId));
    }
}

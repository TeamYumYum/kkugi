package com.ssafy.kkugi.domain.member.model;

import java.util.Arrays;
import java.util.Optional;

/**
 * 소셜 계정 제공자. {@code social_account.provider} 컬럼(ERD 2장). {@code EMAIL_DEV}는 소셜 심사 지연에 대비한 개발용이며 설정을
 * 켠 환경에서만 로그인된다. 운영에서는 인공 트래픽용으로 켠다(docs/design/auth.md 5.5절). {@code REVIEW}는 Play 심사용 테스트 계정이며
 * 비밀번호 설정이 있는 환경에서만 로그인된다 (docs/design/auth.md 5.7절).
 */
public enum SocialProvider {
    KAKAO("kakao"),
    GOOGLE("google"),
    EMAIL_DEV(null),
    REVIEW(null);

    /**
     * 로그인 경로 {@code /api/v1/auth/login/{provider}}의 값. 개발용과 심사용은 별도 경로({@code /login/dev}, {@code
     * /login/review})라 null이다.
     */
    private final String loginPath;

    SocialProvider(String loginPath) {
        this.loginPath = loginPath;
    }

    public static Optional<SocialProvider> fromLoginPath(String path) {
        return Arrays.stream(values())
                .filter(provider -> provider.loginPath != null && provider.loginPath.equals(path))
                .findFirst();
    }
}

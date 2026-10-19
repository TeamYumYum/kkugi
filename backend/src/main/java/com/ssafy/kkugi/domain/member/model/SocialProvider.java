package com.ssafy.kkugi.domain.member.model;

import java.util.Arrays;
import java.util.Optional;

/**
 * 소셜 계정 제공자. {@code social_account.provider} 컬럼(ERD 2장). {@code EMAIL_DEV}는 소셜 심사 지연에 대비한 개발용이며
 * 운영에서는 설정으로 꺼진다.
 */
public enum SocialProvider {
    KAKAO("kakao"),
    GOOGLE("google"),
    EMAIL_DEV(null);

    /** 로그인 경로 {@code /api/v1/auth/login/{provider}}의 값. 개발용은 별도 경로({@code /login/dev})라 null이다. */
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

package com.ssafy.kkugi.global.security.jwt;

/**
 * 자체 발급 JWT의 클레임 이름과 값(docs/design/auth.md 2장). 표준 클레임 {@code sub}·{@code jti}·{@code iat}·{@code
 * exp}는 그대로 쓴다.
 */
public final class JwtClaims {

    /** 회원 역할. {@code USER} 또는 {@code ADMIN}. */
    public static final String ROLE = "role";

    /** 토큰 종류. 액세스 토큰만 보호 API에 쓸 수 있다. */
    public static final String TYPE = "typ";

    public static final String TYPE_ACCESS = "access";
    public static final String TYPE_REFRESH = "refresh";

    private JwtClaims() {}
}

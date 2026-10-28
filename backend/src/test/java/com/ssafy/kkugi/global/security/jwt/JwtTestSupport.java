package com.ssafy.kkugi.global.security.jwt;

import com.ssafy.kkugi.global.properties.AuthProperties;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import java.time.Clock;
import javax.crypto.SecretKey;

/**
 * JWT 단위 테스트가 같은 방식으로 {@link JwtTokenService}를 만들게 하는 도우미. 빈 없이 {@link JwtConfig}의 팩토리 메서드를 그대로 쓴다.
 */
public final class JwtTestSupport {

    public static final String SECRET = "test-only-jwt-secret-not-for-production-0123456789";
    public static final String OTHER_SECRET = "another-test-only-secret-key-value-9876543210abcdef";

    private JwtTestSupport() {}

    public static AuthProperties properties(String secret) {
        return new AuthProperties(secret, 30, 14, false, null);
    }

    public static JwtTokenService tokenService(String secret, Clock clock) {
        JwtConfig config = new JwtConfig();
        AuthProperties properties = properties(secret);
        SecretKey key = config.jwtSecretKey(properties);
        return new JwtTokenService(
                config.jwtEncoder(key), config.jwtDecoder(key), key, properties, clock);
    }

    public static AuthenticatedMember member(long memberId, MemberRole role) {
        return new AuthenticatedMember(memberId, role);
    }
}

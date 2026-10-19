package com.ssafy.kkugi.global.security.jwt;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import com.ssafy.kkugi.global.properties.AuthProperties;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import javax.crypto.SecretKey;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtValidationException;
import org.springframework.stereotype.Component;

/**
 * 자체 발급 JWT의 인코딩과 디코딩(docs/design/auth.md 2장). 저장소나 회원 조회는 모른다.
 *
 * <p>클레임은 {@code sub}(memberId), {@code role}, {@code jti}, {@code iat}, {@code exp}, {@code typ}만
 * 둔다. 개인정보는 넣지 않는다.
 */
@Component
public class JwtTokenService {

    /** 디코더가 만료를 알릴 때 쓰는 오류 설명의 일부. Spring Security의 {@code JwtTimestampValidator} 문구다. */
    private static final String EXPIRED_MARKER = "expired";

    private final JwtEncoder encoder;
    private final JwtDecoder accessDecoder;
    private final JwtDecoder refreshDecoder;
    private final AuthProperties properties;
    private final Clock clock;

    public JwtTokenService(
            JwtEncoder jwtEncoder,
            JwtDecoder jwtDecoder,
            SecretKey jwtSecretKey,
            AuthProperties properties,
            Clock authClock) {
        this.encoder = jwtEncoder;
        this.accessDecoder = jwtDecoder;
        this.refreshDecoder = JwtConfig.decoderFor(jwtSecretKey, JwtClaims.TYPE_REFRESH);
        this.properties = properties;
        this.clock = authClock;
    }

    public String createAccessToken(AuthenticatedMember member, String jti) {
        return encode(member, jti, JwtClaims.TYPE_ACCESS, properties.accessTtl());
    }

    public String createRefreshToken(AuthenticatedMember member, String jti) {
        return encode(member, jti, JwtClaims.TYPE_REFRESH, properties.refreshTtl());
    }

    /**
     * 액세스 토큰을 읽는다. 만료는 {@code AUTH_TOKEN_EXPIRED}, 그 밖의 실패는 {@code UNAUTHORIZED}다. 보호 API는 리소스 서버가
     * 같은 디코더로 검증하므로 이 메서드는 서비스 단계에서 토큰을 직접 볼 때만 쓴다.
     */
    public AuthenticatedMember parseAccessToken(String token) {
        Jwt jwt =
                decode(accessDecoder, token, ErrorCode.AUTH_TOKEN_EXPIRED, ErrorCode.UNAUTHORIZED);
        return toMember(jwt);
    }

    /** 리프레시 토큰을 읽는다. 만료를 포함한 모든 실패는 {@code AUTH_REFRESH_INVALID}다. 화이트리스트 확인은 호출자가 한다. */
    public RefreshClaims parseRefreshToken(String token) {
        Jwt jwt =
                decode(
                        refreshDecoder,
                        token,
                        ErrorCode.AUTH_REFRESH_INVALID,
                        ErrorCode.AUTH_REFRESH_INVALID);
        return new RefreshClaims(toMember(jwt), jwt.getId());
    }

    private String encode(AuthenticatedMember member, String jti, String type, Duration ttl) {
        Instant now = clock.instant();
        JwtClaimsSet claims =
                JwtClaimsSet.builder()
                        .subject(String.valueOf(member.memberId()))
                        .id(jti)
                        .issuedAt(now)
                        .expiresAt(now.plus(ttl))
                        .claim(JwtClaims.ROLE, member.role().name())
                        .claim(JwtClaims.TYPE, type)
                        .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    private static Jwt decode(
            JwtDecoder decoder, String token, ErrorCode expiredCode, ErrorCode invalidCode) {
        try {
            return decoder.decode(token);
        } catch (JwtValidationException e) {
            boolean expired =
                    e.getErrors().stream()
                            .anyMatch(
                                    error ->
                                            error.getDescription() != null
                                                    && error.getDescription()
                                                            .contains(EXPIRED_MARKER));
            throw new BusinessException(expired ? expiredCode : invalidCode);
        } catch (JwtException e) {
            throw new BusinessException(invalidCode);
        }
    }

    private static AuthenticatedMember toMember(Jwt jwt) {
        return new AuthenticatedMember(
                Long.parseLong(jwt.getSubject()),
                MemberRole.valueOf(jwt.getClaimAsString(JwtClaims.ROLE)));
    }

    /**
     * 리프레시 토큰에서 읽은 값.
     *
     * @param member 토큰의 회원과 역할
     * @param jti 토큰 ID. 화이트리스트 키
     */
    public record RefreshClaims(AuthenticatedMember member, String jti) {}
}

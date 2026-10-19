package com.ssafy.kkugi.global.security.jwt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

// 플랜 T1~T3. 발급과 파싱, 만료·서명 실패의 오류 코드.
class JwtTokenServiceTest {

    private static final AuthenticatedMember MEMBER = JwtTestSupport.member(7L, MemberRole.USER);

    @Test
    void issuesAccessTokenWithMemberIdAndRole() {
        // 디코더는 시스템 시계로 만료를 검사하므로 발급 시각도 현재 기준이어야 한다
        Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        JwtTokenService service =
                JwtTestSupport.tokenService(
                        JwtTestSupport.SECRET, Clock.fixed(now, ZoneOffset.UTC));

        String token = service.createAccessToken(MEMBER, "jti-1");

        JwtDecoder decoder =
                JwtConfig.decoderFor(
                        new JwtConfig()
                                .jwtSecretKey(JwtTestSupport.properties(JwtTestSupport.SECRET)),
                        JwtClaims.TYPE_ACCESS);
        Jwt jwt = decoder.decode(token);
        assertThat(jwt.getSubject()).isEqualTo("7");
        assertThat(jwt.getClaimAsString(JwtClaims.ROLE)).isEqualTo("USER");
        assertThat(jwt.getId()).isEqualTo("jti-1");
        assertThat(jwt.getExpiresAt().getEpochSecond())
                .isEqualTo(now.plus(Duration.ofMinutes(30)).getEpochSecond());
    }

    @Test
    void rejectsExpiredAccessToken() {
        // 35분 전에 발급한 30분짜리 토큰. 기본 허용 오차(60초)를 넘겨 만료됐다
        Clock past = Clock.fixed(Instant.now().minus(Duration.ofMinutes(35)), ZoneOffset.UTC);
        String expired =
                JwtTestSupport.tokenService(JwtTestSupport.SECRET, past)
                        .createAccessToken(MEMBER, "jti-expired");
        JwtTokenService service =
                JwtTestSupport.tokenService(JwtTestSupport.SECRET, Clock.systemUTC());

        assertThatThrownBy(() -> service.parseAccessToken(expired))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.AUTH_TOKEN_EXPIRED);
    }

    @Test
    void rejectsTokenSignedWithOtherKey() {
        String foreign =
                JwtTestSupport.tokenService(JwtTestSupport.OTHER_SECRET, Clock.systemUTC())
                        .createAccessToken(MEMBER, "jti-foreign");
        JwtTokenService service =
                JwtTestSupport.tokenService(JwtTestSupport.SECRET, Clock.systemUTC());

        assertThatThrownBy(() -> service.parseAccessToken(foreign))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.UNAUTHORIZED);
    }

    @Test
    void parsesValidAccessToken() {
        JwtTokenService service =
                JwtTestSupport.tokenService(JwtTestSupport.SECRET, Clock.systemUTC());
        String token = service.createAccessToken(MEMBER, "jti-2");

        assertThat(service.parseAccessToken(token)).isEqualTo(MEMBER);
    }

    @Test
    void accessTokenIsNotAcceptedAsRefreshToken() {
        JwtTokenService service =
                JwtTestSupport.tokenService(JwtTestSupport.SECRET, Clock.systemUTC());
        String access = service.createAccessToken(MEMBER, "jti-3");

        assertThatThrownBy(() -> service.parseRefreshToken(access))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.AUTH_REFRESH_INVALID);
    }

    @Test
    void expiredRefreshTokenIsInvalidNotExpired() {
        Clock past = Clock.fixed(Instant.now().minus(Duration.ofDays(15)), ZoneOffset.UTC);
        String expired =
                JwtTestSupport.tokenService(JwtTestSupport.SECRET, past)
                        .createRefreshToken(MEMBER, "jti-old");
        JwtTokenService service =
                JwtTestSupport.tokenService(JwtTestSupport.SECRET, Clock.systemUTC());

        assertThatThrownBy(() -> service.parseRefreshToken(expired))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.AUTH_REFRESH_INVALID);
    }
}

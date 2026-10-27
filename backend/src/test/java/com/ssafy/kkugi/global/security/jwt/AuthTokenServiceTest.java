package com.ssafy.kkugi.global.security.jwt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import java.time.Clock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// 플랜 T9~T11. 리프레시 토큰의 회전, 재사용 거부, 로그아웃.
class AuthTokenServiceTest {

    private static final AuthenticatedMember MEMBER = JwtTestSupport.member(7L, MemberRole.USER);

    private JwtTokenService jwtTokenService;
    private InMemoryRefreshTokenStore store;
    private AuthTokenService service;

    @BeforeEach
    void setUp() {
        jwtTokenService = JwtTestSupport.tokenService(JwtTestSupport.SECRET, Clock.systemUTC());
        store = new InMemoryRefreshTokenStore();
        service =
                new AuthTokenService(
                        jwtTokenService, store, JwtTestSupport.properties(JwtTestSupport.SECRET));
    }

    @Test
    void issueStoresRefreshTokenAndReturnsPair() {
        TokenPair pair = service.issue(MEMBER);

        String jti = jwtTokenService.parseRefreshToken(pair.refreshToken()).jti();
        assertThat(store.contains(7L, jti)).isTrue();
        assertThat(jwtTokenService.parseAccessToken(pair.accessToken())).isEqualTo(MEMBER);
    }

    @Test
    void refreshRotatesToken() {
        TokenPair first = service.issue(MEMBER);
        String firstJti = jwtTokenService.parseRefreshToken(first.refreshToken()).jti();

        TokenPair second = service.refresh(first.refreshToken());

        String secondJti = jwtTokenService.parseRefreshToken(second.refreshToken()).jti();
        assertThat(second.refreshToken()).isNotEqualTo(first.refreshToken());
        assertThat(store.contains(7L, firstJti)).isFalse();
        assertThat(store.contains(7L, secondJti)).isTrue();
        assertThat(jwtTokenService.parseAccessToken(second.accessToken())).isEqualTo(MEMBER);
    }

    // 플랜 S15P31E101-266 T3·T4. 토큰 쌍은 발급한 역할을 싣고, 재발급은 리프레시 토큰의 역할을 따른다
    @Test
    void pairCarriesRoleAndRefreshKeepsIt() {
        AuthenticatedMember admin = JwtTestSupport.member(8L, MemberRole.ADMIN);

        TokenPair first = service.issue(admin);
        TokenPair second = service.refresh(first.refreshToken());

        assertThat(service.issue(MEMBER).role()).isEqualTo(MemberRole.USER);
        assertThat(first.role()).isEqualTo(MemberRole.ADMIN);
        assertThat(second.role()).isEqualTo(MemberRole.ADMIN);
    }

    @Test
    void reusedRefreshTokenIsRejected() {
        TokenPair first = service.issue(MEMBER);
        service.refresh(first.refreshToken());

        assertThatThrownBy(() -> service.refresh(first.refreshToken()))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.AUTH_REFRESH_INVALID);
    }

    @Test
    void logoutInvalidatesRefreshToken() {
        TokenPair pair = service.issue(MEMBER);

        service.logout(7L);

        assertThat(store.size()).isZero();
        assertThatThrownBy(() -> service.refresh(pair.refreshToken()))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.AUTH_REFRESH_INVALID);
    }

    @Test
    void logoutLeavesOtherMembersTokens() {
        TokenPair mine = service.issue(MEMBER);
        TokenPair other = service.issue(JwtTestSupport.member(8L, MemberRole.USER));

        service.logout(7L);

        assertThatThrownBy(() -> service.refresh(mine.refreshToken()))
                .isInstanceOf(BusinessException.class);
        assertThat(service.refresh(other.refreshToken())).isNotNull();
    }
}

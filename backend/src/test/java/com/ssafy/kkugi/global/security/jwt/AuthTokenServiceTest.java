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
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

// 플랜 T9~T11. 리프레시 토큰의 회전, 재사용 거부, 로그아웃. 응답 유실 구제는 S15P31E101-196 플랜 T1~T5·T7·T8.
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

    // S15P31E101-196 플랜 T2. 후계를 쓴 뒤의 이전 토큰 재사용은 거절한다(기존 reusedRefreshTokenIsRejected를 바꿈)
    @Test
    void reuseAfterSuccessorUsedIsRejected() {
        TokenPair first = service.issue(MEMBER);
        TokenPair second = service.refresh(first.refreshToken());
        TokenPair third = service.refresh(second.refreshToken());

        assertRefreshInvalid(first.refreshToken());
        assertThat(store.contains(7L, jtiOf(third))).isTrue();
    }

    // S15P31E101-196 플랜 T1. 재발급 응답이 유실돼 이전 토큰으로 다시 오면 후계를 폐기하고 새 쌍을 준다
    @Test
    void lostResponseIsRescued() {
        TokenPair first = service.issue(MEMBER);
        TokenPair lost = service.refresh(first.refreshToken());

        TokenPair rescued = service.refresh(first.refreshToken());

        assertThat(store.contains(7L, jtiOf(lost))).isFalse();
        assertThat(store.contains(7L, jtiOf(rescued))).isTrue();
        assertThat(jwtTokenService.parseAccessToken(rescued.accessToken())).isEqualTo(MEMBER);
        assertRefreshInvalid(lost.refreshToken());
        assertThat(service.refresh(rescued.refreshToken())).isNotNull();
    }

    // S15P31E101-196 플랜 T4. 구제 응답도 유실되면 같은 이전 토큰으로 다시 구제한다
    @Test
    void lostRescueIsRescuedAgain() {
        TokenPair first = service.issue(MEMBER);
        service.refresh(first.refreshToken());
        TokenPair lostRescue = service.refresh(first.refreshToken());

        TokenPair rescuedAgain = service.refresh(first.refreshToken());

        assertThat(store.contains(7L, jtiOf(lostRescue))).isFalse();
        assertThat(store.contains(7L, jtiOf(rescuedAgain))).isTrue();
        assertThat(store.size()).isEqualTo(1);
    }

    // S15P31E101-196 플랜 T3. 같은 이전 토큰의 구제 요청이 동시에 와도 살아 있는 토큰은 하나다. 늦게 온 요청은 앞선 구제를 응답 유실로 보고
    // 다시 구제할 수 있으므로 여러 요청이 성공할 수 있지만, 마지막에 구제된 쌍만 살아 있다
    @Test
    void concurrentRescueLeavesOneLiveToken() throws Exception {
        TokenPair first = service.issue(MEMBER);
        service.refresh(first.refreshToken());
        int attempts = 8;
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(attempts);
        try {
            List<Future<TokenPair>> results = new ArrayList<>();
            for (int i = 0; i < attempts; i++) {
                results.add(
                        pool.submit(
                                () -> {
                                    start.await();
                                    try {
                                        return service.refresh(first.refreshToken());
                                    } catch (BusinessException e) {
                                        assertThat(e.getErrorCode())
                                                .isEqualTo(ErrorCode.AUTH_REFRESH_INVALID);
                                        return null;
                                    }
                                }));
            }
            start.countDown();
            List<TokenPair> rescued = new ArrayList<>();
            for (Future<TokenPair> result : results) {
                TokenPair pair = result.get(10, TimeUnit.SECONDS);
                if (pair != null) {
                    rescued.add(pair);
                }
            }
            assertThat(rescued).isNotEmpty();
            assertThat(store.size()).isEqualTo(1);
            assertThat(rescued.stream().filter(pair -> store.contains(7L, jtiOf(pair)))).hasSize(1);
        } finally {
            pool.shutdownNow();
        }
    }

    // S15P31E101-196 플랜 T5. 로그아웃은 회전 기록도 지워 이전 토큰을 구제하지 않는다
    @Test
    void logoutClearsSuccessorRecords() {
        TokenPair first = service.issue(MEMBER);
        service.refresh(first.refreshToken());

        service.logout(7L);

        assertThat(store.countOf(7L)).isZero();
        assertRefreshInvalid(first.refreshToken());
    }

    // S15P31E101-196 플랜 T7. 서명이 틀리거나 만료된 이전 토큰은 회전 기록을 보지 않고 거절한다
    @Test
    void invalidSignatureOrExpiredIgnoresSuccessor() {
        Clock past = Clock.fixed(Instant.now().minus(Duration.ofDays(15)), ZoneOffset.UTC);
        String expired =
                JwtTestSupport.tokenService(JwtTestSupport.SECRET, past)
                        .createRefreshToken(MEMBER, "expired-jti");
        store.saveSuccessor(7L, "expired-jti", "expired-successor", Duration.ofDays(14));
        store.save(7L, "expired-successor", Duration.ofDays(14));
        TokenPair first = service.issue(MEMBER);
        TokenPair successor = service.refresh(first.refreshToken());
        String token = first.refreshToken();
        // 서명 가운데 글자를 바꾼다. 끝 글자는 남는 비트만 바뀌어 서명이 그대로일 수 있다(리뷰 U5)
        int middle = token.lastIndexOf('.') + (token.length() - token.lastIndexOf('.')) / 2;
        char replaced = token.charAt(middle) == 'A' ? 'B' : 'A';
        String tampered = token.substring(0, middle) + replaced + token.substring(middle + 1);

        assertRefreshInvalid(expired);
        assertRefreshInvalid(tampered);
        assertThat(store.contains(7L, "expired-successor")).isTrue();
        assertThat(store.contains(7L, jtiOf(successor))).isTrue();
    }

    // S15P31E101-196 플랜 T8. 화이트리스트에도 회전 기록에도 없는 토큰은 거절한다
    @Test
    void unknownTokenWithoutSuccessorIsRejected() {
        String unknown = jwtTokenService.createRefreshToken(MEMBER, "never-issued");

        assertRefreshInvalid(unknown);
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

    private void assertRefreshInvalid(String refreshToken) {
        assertThatThrownBy(() -> service.refresh(refreshToken))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.AUTH_REFRESH_INVALID);
    }

    private String jtiOf(TokenPair pair) {
        return jwtTokenService.parseRefreshToken(pair.refreshToken()).jti();
    }
}

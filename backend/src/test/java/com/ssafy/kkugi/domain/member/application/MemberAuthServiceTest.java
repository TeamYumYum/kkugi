package com.ssafy.kkugi.domain.member.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;

import com.ssafy.kkugi.domain.member.model.Member;
import com.ssafy.kkugi.domain.member.model.MemberRepository;
import com.ssafy.kkugi.domain.member.model.MemberStatus;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.AuthTokenService;
import com.ssafy.kkugi.global.security.jwt.InMemoryRefreshTokenStore;
import com.ssafy.kkugi.global.security.jwt.JwtTestSupport;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService.RefreshClaims;
import com.ssafy.kkugi.global.security.jwt.TokenPair;
import java.time.Clock;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

// 플랜 T23~T25. 첫 로그인 가입, 재로그인, 동시 가입 경합, 모르는 provider. 재발급의 탈퇴 회원 분기는 S15P31E101-294 플랜 T6·T7.
@ExtendWith(MockitoExtension.class)
class MemberAuthServiceTest {

    private static final SocialIdentity KAKAO_IDENTITY =
            new SocialIdentity(SocialProvider.KAKAO, "12345", "a@b.c");
    private static final TokenPair TOKENS = new TokenPair("access", "refresh", MemberRole.USER);

    @Mock private MemberRepository memberRepository;
    @Mock private MemberRegistrar memberRegistrar;
    @Mock private SocialIdentityVerifierRegistry verifiers;
    @Mock private AuthTokenService authTokenService;
    @Mock private JwtTokenService jwtTokenService;
    @Mock private SocialIdentityVerifier kakaoVerifier;

    @InjectMocks private MemberAuthService service;

    @Test
    void firstSocialLoginCreatesMember() {
        given(verifiers.get(SocialProvider.KAKAO)).willReturn(kakaoVerifier);
        given(kakaoVerifier.verify("kakao-token")).willReturn(KAKAO_IDENTITY);
        given(memberRepository.findBySocialIdentity(SocialProvider.KAKAO, "12345"))
                .willReturn(Optional.empty());
        given(memberRegistrar.register(KAKAO_IDENTITY)).willReturn(savedMember(1L));
        given(authTokenService.issue(new AuthenticatedMember(1L, MemberRole.USER)))
                .willReturn(TOKENS);

        LoginResult result = service.loginWithSocial("kakao", "kakao-token");

        assertThat(result.memberId()).isEqualTo(1L);
        assertThat(result.onboarded()).isFalse();
        assertThat(result.tokens()).isEqualTo(TOKENS);
        then(memberRegistrar).should().register(KAKAO_IDENTITY);
    }

    @Test
    void secondSocialLoginReturnsExistingMember() {
        given(verifiers.get(SocialProvider.KAKAO)).willReturn(kakaoVerifier);
        given(kakaoVerifier.verify("kakao-token")).willReturn(KAKAO_IDENTITY);
        Member existing = savedMember(1L);
        given(memberRepository.findBySocialIdentity(SocialProvider.KAKAO, "12345"))
                .willReturn(Optional.of(existing));
        given(authTokenService.issue(any())).willReturn(TOKENS);

        LoginResult result = service.loginWithSocial("kakao", "kakao-token");

        assertThat(result.memberId()).isEqualTo(1L);
        then(memberRegistrar).should(never()).register(any());
    }

    @Test
    void duplicateInsertRaceReturnsExistingMember() {
        given(verifiers.get(SocialProvider.KAKAO)).willReturn(kakaoVerifier);
        given(kakaoVerifier.verify("kakao-token")).willReturn(KAKAO_IDENTITY);
        Member winner = savedMember(1L);
        given(memberRepository.findBySocialIdentity(SocialProvider.KAKAO, "12345"))
                .willReturn(Optional.empty(), Optional.of(winner));
        given(memberRegistrar.register(KAKAO_IDENTITY))
                .willThrow(new DataIntegrityViolationException("uk_social_account"));
        given(authTokenService.issue(any())).willReturn(TOKENS);

        LoginResult result = service.loginWithSocial("kakao", "kakao-token");

        assertThat(result.memberId()).isEqualTo(1L);
    }

    @Test
    void unknownProviderPathIsNotFound() {
        assertThatThrownBy(() -> service.loginWithSocial("dev", "token"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.NOT_FOUND);
        then(verifiers).should(never()).get(any());
    }

    @Test
    void devEmailLoginUsesEmailAsProviderUserId() {
        SocialIdentity devIdentity =
                new SocialIdentity(SocialProvider.EMAIL_DEV, "dev@kkugi.test", "dev@kkugi.test");
        given(memberRepository.findBySocialIdentity(SocialProvider.EMAIL_DEV, "dev@kkugi.test"))
                .willReturn(Optional.empty());
        given(memberRegistrar.register(devIdentity)).willReturn(savedMember(3L));
        given(authTokenService.issue(any())).willReturn(TOKENS);

        LoginResult result = service.loginWithDevEmail("dev@kkugi.test");

        assertThat(result.memberId()).isEqualTo(3L);
        then(verifiers).should(never()).get(any());
    }

    // S15P31E101-294 플랜 T6
    @Test
    void 탈퇴한_회원의_재발급은_토큰을_지우고_MEMBER_WITHDRAWN() {
        given(jwtTokenService.parseRefreshToken("refresh-7")).willReturn(claimsOf(7L));
        given(memberRepository.existsByIdAndStatus(7L, MemberStatus.DEACTIVATED)).willReturn(true);

        assertThatThrownBy(() -> service.refresh("refresh-7"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.MEMBER_WITHDRAWN);
        then(authTokenService).should().logout(7L);
        then(authTokenService).should(never()).refresh(any());
    }

    // S15P31E101-294 플랜 T7
    @Test
    void 활성_회원의_재발급은_토큰_서비스에_맡긴다() {
        given(jwtTokenService.parseRefreshToken("refresh-7")).willReturn(claimsOf(7L));
        given(memberRepository.existsByIdAndStatus(7L, MemberStatus.DEACTIVATED)).willReturn(false);
        given(authTokenService.refresh("refresh-7"))
                .willThrow(new BusinessException(ErrorCode.AUTH_REFRESH_INVALID));

        assertThatThrownBy(() -> service.refresh("refresh-7"))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.AUTH_REFRESH_INVALID);
        then(authTokenService).should(never()).logout(anyLong());
    }

    // S15P31E101-196 플랜 T6. 회전된 토큰이라도 탈퇴 회원이면 구제하지 않고 MEMBER_WITHDRAWN이며, 회전 기록까지 지운다
    @Test
    void 탈퇴한_회원의_회전된_토큰은_구제하지_않고_MEMBER_WITHDRAWN() {
        JwtTokenService jwt = JwtTestSupport.tokenService(JwtTestSupport.SECRET, Clock.systemUTC());
        InMemoryRefreshTokenStore store = new InMemoryRefreshTokenStore();
        AuthTokenService tokens =
                new AuthTokenService(jwt, store, JwtTestSupport.properties(JwtTestSupport.SECRET));
        MemberAuthService realService =
                new MemberAuthService(
                        memberRepository,
                        memberRegistrar,
                        verifiers,
                        tokens,
                        jwt,
                        JwtTestSupport.properties(JwtTestSupport.SECRET));
        TokenPair first = tokens.issue(new AuthenticatedMember(7L, MemberRole.USER));
        tokens.refresh(first.refreshToken());
        given(memberRepository.existsByIdAndStatus(7L, MemberStatus.DEACTIVATED)).willReturn(true);

        assertThatThrownBy(() -> realService.refresh(first.refreshToken()))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.MEMBER_WITHDRAWN);
        assertThat(store.countOf(7L)).isZero();
    }

    private static RefreshClaims claimsOf(long memberId) {
        return new RefreshClaims(new AuthenticatedMember(memberId, MemberRole.USER), "jti");
    }

    // 엔티티 id는 DB가 채운다. 저장된 상태를 흉내 내려고 직접 넣는다
    private static Member savedMember(Long id) {
        Member member = Member.register(SocialProvider.KAKAO, "12345", "a@b.c");
        ReflectionTestUtils.setField(member, "id", id);
        return member;
    }
}

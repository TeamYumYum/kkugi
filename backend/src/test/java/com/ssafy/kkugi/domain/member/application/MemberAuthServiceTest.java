package com.ssafy.kkugi.domain.member.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;

import com.ssafy.kkugi.domain.member.model.Member;
import com.ssafy.kkugi.domain.member.model.SocialAccount;
import com.ssafy.kkugi.domain.member.model.SocialAccountRepository;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.AuthTokenService;
import com.ssafy.kkugi.global.security.jwt.TokenPair;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;

// 플랜 T23~T25. 첫 로그인 가입, 재로그인, 동시 가입 경합, 모르는 provider.
@ExtendWith(MockitoExtension.class)
class MemberAuthServiceTest {

    private static final SocialIdentity KAKAO_IDENTITY =
            new SocialIdentity(SocialProvider.KAKAO, "12345", "a@b.c");
    private static final TokenPair TOKENS = new TokenPair("access", "refresh");

    @Mock private SocialAccountRepository socialAccountRepository;
    @Mock private MemberRegistrar memberRegistrar;
    @Mock private SocialIdentityVerifierRegistry verifiers;
    @Mock private AuthTokenService authTokenService;
    @Mock private SocialIdentityVerifier kakaoVerifier;

    @InjectMocks private MemberAuthService service;

    @Test
    void firstSocialLoginCreatesMember() {
        given(verifiers.get(SocialProvider.KAKAO)).willReturn(kakaoVerifier);
        given(kakaoVerifier.verify("kakao-token")).willReturn(KAKAO_IDENTITY);
        given(
                        socialAccountRepository.findByProviderAndProviderUserId(
                                SocialProvider.KAKAO, "12345"))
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
        given(
                        socialAccountRepository.findByProviderAndProviderUserId(
                                SocialProvider.KAKAO, "12345"))
                .willReturn(Optional.of(linked(existing)));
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
        given(
                        socialAccountRepository.findByProviderAndProviderUserId(
                                SocialProvider.KAKAO, "12345"))
                .willReturn(Optional.empty(), Optional.of(linked(winner)));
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
        given(
                        socialAccountRepository.findByProviderAndProviderUserId(
                                SocialProvider.EMAIL_DEV, "dev@kkugi.test"))
                .willReturn(Optional.empty());
        given(memberRegistrar.register(devIdentity)).willReturn(savedMember(3L));
        given(authTokenService.issue(any())).willReturn(TOKENS);

        LoginResult result = service.loginWithDevEmail("dev@kkugi.test");

        assertThat(result.memberId()).isEqualTo(3L);
        then(verifiers).should(never()).get(any());
    }

    // 엔티티 id는 DB가 채운다. 저장된 상태를 흉내 내려고 직접 넣는다
    private static Member savedMember(Long id) {
        Member member = Member.register();
        ReflectionTestUtils.setField(member, "id", id);
        return member;
    }

    private static SocialAccount linked(Member member) {
        return SocialAccount.link(member, SocialProvider.KAKAO, "12345", "a@b.c");
    }
}

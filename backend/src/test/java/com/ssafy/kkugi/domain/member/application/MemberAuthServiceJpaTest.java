package com.ssafy.kkugi.domain.member.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;

import com.ssafy.kkugi.domain.member.model.Member;
import com.ssafy.kkugi.domain.member.model.MemberRepository;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.AuthTokenService;
import com.ssafy.kkugi.global.security.jwt.TokenPair;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

// 플랜 T23~T25를 실제 DB(H2)로 다시 확인한다. 로그인 흐름은 트랜잭션 밖이고 등록만 짧은 트랜잭션이라는 전제(플랜 이탈 4 수정본)를
// 그대로 태운다. MySQL REPEATABLE READ에서의 스냅샷 동작은 compose MySQL 대체 검증으로 본다.
@SpringBootTest
class MemberAuthServiceJpaTest {

    private static final TokenPair TOKENS = new TokenPair("access", "refresh", MemberRole.USER);

    @Autowired private MemberAuthService service;
    @Autowired private MemberRepository memberRepository;
    @Autowired private MemberWithdrawer memberWithdrawer;
    @MockitoSpyBean private MemberRegistrar memberRegistrar;
    @MockitoBean private SocialIdentityVerifierRegistry verifiers;
    @MockitoBean private AuthTokenService authTokenService;

    private SocialIdentityVerifier kakaoVerifier;

    /** 경합 테스트에서 "상대 요청"의 등록을 수행하는 등록기. 저장소 호출마다 커밋되므로 이 요청의 재조회에 보인다. */
    private MemberRegistrar otherRequestRegistrar;

    @BeforeEach
    void setUp() {
        kakaoVerifier = Mockito.mock(SocialIdentityVerifier.class);
        given(verifiers.get(SocialProvider.KAKAO)).willReturn(kakaoVerifier);
        given(authTokenService.issue(any())).willReturn(TOKENS);
        otherRequestRegistrar = new MemberRegistrar(memberRepository);
    }

    @Test
    void firstLoginCreatesMemberAndSecondLoginReusesIt() {
        SocialIdentity identity = new SocialIdentity(SocialProvider.KAKAO, "jpa-1", "a@b.c");
        given(kakaoVerifier.verify("token-1")).willReturn(identity);
        long membersBefore = memberRepository.count();

        LoginResult first = service.loginWithSocial("kakao", "token-1");
        LoginResult second = service.loginWithSocial("kakao", "token-1");

        assertThat(first.memberId()).isNotNull();
        assertThat(second.memberId()).isEqualTo(first.memberId());
        assertThat(first.onboarded()).isFalse();
        assertThat(memberRepository.count()).isEqualTo(membersBefore + 1);
        assertThat(
                        memberRepository
                                .findBySocialIdentity(SocialProvider.KAKAO, "jpa-1")
                                .map(Member::getId))
                .contains(first.memberId());
    }

    @Test
    void duplicateRegistrationIsRejectedByUniqueConstraintAndRolledBack() {
        SocialIdentity identity = new SocialIdentity(SocialProvider.KAKAO, "jpa-dup", null);
        memberRegistrar.register(identity);
        long membersBefore = memberRepository.count();

        assertThatThrownBy(() -> memberRegistrar.register(identity))
                .isInstanceOf(DataIntegrityViolationException.class);

        // 회원과 함께 저장되는 소셜 계정이 유일 제약에 걸리면 같은 트랜잭션의 회원 저장도 롤백된다
        assertThat(memberRepository.count()).isEqualTo(membersBefore);
    }

    @Test
    void duplicateInsertRaceReturnsExistingMemberFromFreshQuery() {
        // 경합을 흉내 낸다: 이 요청의 등록이 실행되는 사이 상대 요청이 먼저 커밋했고, 이 요청은 유일 제약에 걸린다
        SocialIdentity identity = new SocialIdentity(SocialProvider.KAKAO, "jpa-race", null);
        given(kakaoVerifier.verify("token-race")).willReturn(identity);
        long[] winnerId = new long[1];
        willAnswer(
                        invocation -> {
                            // 상대 요청은 다른 스레드(다른 트랜잭션)에서 먼저 커밋한다. 이 스텁은 등록기의 트랜잭션 프록시
                            // 안에서 실행되므로 같은 스레드에서 저장하면 아래 예외와 함께 롤백되어 경합을 흉내 내지 못한다
                            ExecutorService otherRequest = Executors.newSingleThreadExecutor();
                            try {
                                Member winner =
                                        otherRequest
                                                .submit(
                                                        () ->
                                                                otherRequestRegistrar.register(
                                                                        identity))
                                                .get();
                                winnerId[0] = winner.getId();
                            } finally {
                                otherRequest.shutdown();
                            }
                            throw new DataIntegrityViolationException("uk_social_account");
                        })
                .given(memberRegistrar)
                .register(identity);

        LoginResult result = service.loginWithSocial("kakao", "token-race");

        assertThat(result.memberId()).isEqualTo(winnerId[0]);
    }

    // S15P31E101-282 플랜 T11. 탈퇴가 소셜 계정을 지우므로 같은 소셜 계정의 로그인은 새 회원을 만든다(Q-MEMBER-09)
    @Test
    void 탈퇴한_소셜계정으로_다시_로그인하면_새_회원() {
        SocialIdentity identity = new SocialIdentity(SocialProvider.KAKAO, "jpa-withdrawn", null);
        given(kakaoVerifier.verify("token-withdrawn")).willReturn(identity);
        LoginResult before = service.loginWithSocial("kakao", "token-withdrawn");
        memberWithdrawer.withdraw(before.memberId());

        LoginResult after = service.loginWithSocial("kakao", "token-withdrawn");

        assertThat(after.memberId()).isNotEqualTo(before.memberId());
        assertThat(after.onboarded()).isFalse();
    }
}

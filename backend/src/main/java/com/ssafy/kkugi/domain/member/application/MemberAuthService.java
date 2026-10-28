package com.ssafy.kkugi.domain.member.application;

import com.ssafy.kkugi.domain.member.model.Member;
import com.ssafy.kkugi.domain.member.model.MemberRepository;
import com.ssafy.kkugi.domain.member.model.MemberStatus;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import com.ssafy.kkugi.global.properties.AuthProperties;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.jwt.AuthTokenService;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import com.ssafy.kkugi.global.security.jwt.TokenPair;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * 로그인·재발급·로그아웃 유스케이스(docs/design/auth.md 5장). 소셜 신원 확인은 포트 {@link SocialIdentityVerifier}에, 토큰은
 * {@link AuthTokenService}에 맡기고 여기서는 순서만 조율한다(ADR-0016).
 *
 * <p>이 클래스는 트랜잭션을 열지 않는다. provider HTTP 호출과 Redis 접근이 DB 커넥션을 붙든 채 실행되지 않게 하고, 동시 가입 경합 뒤의 재조회가 이전
 * 스냅샷(MySQL REPEATABLE READ)에 묶이지 않게 하기 위해서다. 쓰기는 {@link MemberRegistrar}의 짧은 트랜잭션에서만 일어나고, 조회는 저장소
 * 메서드 단위 트랜잭션이다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MemberAuthService {

    /** Play 심사용 테스트 계정의 아이디(docs/design/auth.md 5.7절). */
    public static final String REVIEW_LOGIN_ID = "test";

    private final MemberRepository memberRepository;
    private final MemberRegistrar memberRegistrar;
    private final SocialIdentityVerifierRegistry verifiers;
    private final AuthTokenService authTokenService;
    private final JwtTokenService jwtTokenService;
    private final AuthProperties authProperties;

    /**
     * 소셜 로그인(REQ-MEMBER-01·02). 처음이면 회원을 만들고, 같은 소셜 계정이면 기존 회원을 돌려준다.
     *
     * @param providerPath 경로의 provider 값({@code kakao}, {@code google}). 모르는 값은 404
     * @param providerToken 폰 SDK가 받은 provider 토큰
     */
    public LoginResult loginWithSocial(String providerPath, String providerToken) {
        SocialProvider provider =
                SocialProvider.fromLoginPath(providerPath)
                        .orElseThrow(
                                () ->
                                        new BusinessException(
                                                ErrorCode.NOT_FOUND, "지원하지 않는 로그인 방식이다"));
        SocialIdentity identity = verifiers.get(provider).verify(providerToken);
        return login(identity);
    }

    /** 개발용 이메일 로그인. 설정이 켜진 환경에서만 컨트롤러가 존재한다(docs/design/auth.md 5.5절). */
    public LoginResult loginWithDevEmail(String email) {
        return login(new SocialIdentity(SocialProvider.EMAIL_DEV, email, email));
    }

    /**
     * Play 심사용 테스트 계정 로그인(docs/design/auth.md 5.7절). 아이디는 {@value #REVIEW_LOGIN_ID} 하나이고 비밀번호는 설정
     * {@code kkugi.auth.review-login-password}다. 설정이 비어 있으면 404로 닫는다. 아이디와 비밀번호 중 무엇이 틀렸는지 알리지 않는다.
     *
     * <p>회원은 소셜 로그인과 같은 찾기·등록을 탄다. 탈퇴하면 소셜 계정 연결이 지워지므로 다시 로그인하면 새 회원이 된다(Q-MEMBER-09).
     */
    public LoginResult loginWithReviewAccount(String loginId, String password) {
        if (!authProperties.reviewLoginEnabled()) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        // 둘 다 비교한 뒤 판단해 아이디만 맞는 요청과 둘 다 틀린 요청의 응답 시간이 갈리지 않게 한다
        boolean idMatches = constantTimeEquals(loginId, REVIEW_LOGIN_ID);
        boolean passwordMatches =
                constantTimeEquals(password, authProperties.reviewLoginPassword());
        if (!(idMatches & passwordMatches)) {
            log.warn("심사용 로그인 거절");
            throw new BusinessException(ErrorCode.AUTH_REVIEW_LOGIN_INVALID);
        }
        return login(new SocialIdentity(SocialProvider.REVIEW, REVIEW_LOGIN_ID, null));
    }

    private static boolean constantTimeEquals(String actual, String expected) {
        return MessageDigest.isEqual(
                actual.getBytes(StandardCharsets.UTF_8), expected.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 재발급(docs/design/auth.md 5.3). 탈퇴한 회원의 리프레시 토큰은 남은 토큰을 지운 뒤 {@code MEMBER_WITHDRAWN}으로 거절한다.
     * 탈퇴 뒤 토큰 삭제가 실패했거나 다른 기기의 재발급과 겹쳐 토큰이 남아도 로그인이 다시 이어지지 않게 하기 위해서다(REQ-MEMBER-10,
     * S15P31E101-282 리뷰 U2).
     *
     * <p>탈퇴 확인은 화이트리스트 확인보다 먼저 한다. 정상 탈퇴는 리프레시 토큰을 이미 지웠으므로, 화이트리스트를 먼저 보면 쉬던 기기가 탈퇴 사실을 알 수
     * 없다(S15P31E101-294). 서명·만료·종류 검증에 실패한 토큰은 탈퇴 회원의 것이어도 {@code AUTH_REFRESH_INVALID}다.
     */
    public TokenPair refresh(String refreshToken) {
        long memberId = jwtTokenService.parseRefreshToken(refreshToken).member().memberId();
        if (memberRepository.existsByIdAndStatus(memberId, MemberStatus.DEACTIVATED)) {
            authTokenService.logout(memberId);
            throw new BusinessException(ErrorCode.MEMBER_WITHDRAWN);
        }
        return authTokenService.refresh(refreshToken);
    }

    public void logout(long memberId) {
        authTokenService.logout(memberId);
    }

    private LoginResult login(SocialIdentity identity) {
        Member member = findOrRegister(identity);
        TokenPair tokens =
                authTokenService.issue(new AuthenticatedMember(member.getId(), member.getRole()));
        return new LoginResult(member.getId(), member.isOnboarded(), tokens);
    }

    private Member findOrRegister(SocialIdentity identity) {
        return findMember(identity).orElseGet(() -> registerOrFindExisting(identity));
    }

    /**
     * 같은 소셜 계정이 동시에 처음 로그인하면 한쪽은 유일 제약에 걸린다. 그쪽은 다시 조회해 먼저 만들어진 회원을 쓴다. 재조회는 새 트랜잭션이라 상대가 커밋한 행이
     * 보인다.
     */
    private Member registerOrFindExisting(SocialIdentity identity) {
        try {
            return memberRegistrar.register(identity);
        } catch (DataIntegrityViolationException e) {
            log.info("동시 가입 경합으로 등록이 거부되어 기존 회원을 다시 조회한다. provider={}", identity.provider(), e);
            return findMember(identity)
                    .orElseThrow(() -> new BusinessException(ErrorCode.INTERNAL_ERROR));
        }
    }

    private Optional<Member> findMember(SocialIdentity identity) {
        return memberRepository.findBySocialIdentity(
                identity.provider(), identity.providerUserId());
    }
}

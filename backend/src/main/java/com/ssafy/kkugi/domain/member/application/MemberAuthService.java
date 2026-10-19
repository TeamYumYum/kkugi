package com.ssafy.kkugi.domain.member.application;

import com.ssafy.kkugi.domain.member.model.Member;
import com.ssafy.kkugi.domain.member.model.SocialAccount;
import com.ssafy.kkugi.domain.member.model.SocialAccountRepository;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.jwt.AuthTokenService;
import com.ssafy.kkugi.global.security.jwt.TokenPair;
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

    private final SocialAccountRepository socialAccountRepository;
    private final MemberRegistrar memberRegistrar;
    private final SocialIdentityVerifierRegistry verifiers;
    private final AuthTokenService authTokenService;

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

    public TokenPair refresh(String refreshToken) {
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
        return socialAccountRepository
                .findByProviderAndProviderUserId(identity.provider(), identity.providerUserId())
                .map(SocialAccount::getMember);
    }
}

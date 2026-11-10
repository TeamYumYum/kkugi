package com.ssafy.kkugi.global.security.jwt;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import com.ssafy.kkugi.global.properties.AuthProperties;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 토큰 쌍의 발급·재발급·폐기(docs/design/auth.md 5.3·5.4절). 리프레시 토큰은 발급 시 화이트리스트에 넣고, 재발급 시 이전 것을 지운 뒤 새 쌍을
 * 내준다(회전). 로그아웃은 회원의 리프레시 토큰과 회전 기록을 모두 지운다. 액세스 토큰 블랙리스트는 두지 않는다(ADR-0019).
 *
 * <p>회전할 때 이전 토큰의 후계를 기록한다. 재발급 응답이 유실된 클라이언트는 이전 토큰을 그대로 들고 있으므로, 이전 토큰이 다시 오면 후계가 아직 쓰이지 않았을 때만
 * 후계를 폐기하고 새 쌍을 내준다(S15P31E101-196).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AuthTokenService {

    private final JwtTokenService jwtTokenService;
    private final RefreshTokenStore refreshTokenStore;
    private final AuthProperties properties;

    public TokenPair issue(AuthenticatedMember member) {
        return issue(member, UUID.randomUUID().toString());
    }

    public TokenPair refresh(String refreshToken) {
        JwtTokenService.RefreshClaims claims = jwtTokenService.parseRefreshToken(refreshToken);
        long memberId = claims.member().memberId();
        // 지우기가 곧 검사다. 같은 토큰으로 동시에 재발급하면 먼저 지운 쪽만 회전하고, 나머지는 아래 구제 조건을 본다
        if (refreshTokenStore.remove(memberId, claims.jti())) {
            return rotate(claims.member(), claims.jti());
        }
        // 이미 회전된 토큰이다. 후계를 지우는 데 성공하면 후계가 쓰이지 않은 것이므로 응답 유실로 보고 구제한다.
        // 후계를 지우는 것도 원자 연산이라 살아 있는 리프레시는 늘 하나다. 앞선 구제가 회전 기록을 바꾼 뒤 온 요청은 구제 응답 유실과
        // 구분되지 않아 다시 구제되고, 마지막에 구제된 쌍만 살아 있다
        String successor =
                refreshTokenStore
                        .findSuccessor(memberId, claims.jti())
                        .orElseThrow(() -> new BusinessException(ErrorCode.AUTH_REFRESH_INVALID));
        if (!refreshTokenStore.remove(memberId, successor)) {
            // 후계가 이미 쓰였다. 탈취 토큰이나 복제된 탭의 재사용일 수 있어 구분해 남긴다
            log.info("refresh_reuse_rejected memberId={}", memberId);
            throw new BusinessException(ErrorCode.AUTH_REFRESH_INVALID);
        }
        log.info("refresh_rescued memberId={}", memberId);
        return rotate(claims.member(), claims.jti());
    }

    public void logout(long memberId) {
        refreshTokenStore.removeAll(memberId);
    }

    /** 이전 토큰의 후계를 기록한 뒤 새 쌍을 발급한다. 기록을 먼저 써서, 두 쓰기 사이에 실패하면 후계가 화이트리스트에 없으므로 재시도는 회전 전과 같이 거절된다. */
    private TokenPair rotate(AuthenticatedMember member, String previousJti) {
        String refreshJti = UUID.randomUUID().toString();
        refreshTokenStore.saveSuccessor(
                member.memberId(), previousJti, refreshJti, properties.refreshTtl());
        return issue(member, refreshJti);
    }

    private TokenPair issue(AuthenticatedMember member, String refreshJti) {
        String refreshToken = jwtTokenService.createRefreshToken(member, refreshJti);
        refreshTokenStore.save(member.memberId(), refreshJti, properties.refreshTtl());
        String accessToken =
                jwtTokenService.createAccessToken(member, UUID.randomUUID().toString());
        return new TokenPair(accessToken, refreshToken, member.role());
    }
}

package com.ssafy.kkugi.global.security.jwt;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import com.ssafy.kkugi.global.properties.AuthProperties;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 토큰 쌍의 발급·재발급·폐기(docs/design/auth.md 5.3·5.4절). 리프레시 토큰은 발급 시 화이트리스트에 넣고, 재발급 시 이전 것을 지운 뒤 새 쌍을
 * 내준다(회전). 로그아웃은 회원의 리프레시 토큰을 모두 지운다. 액세스 토큰 블랙리스트는 두지 않는다(ADR-0019).
 */
@Component
@RequiredArgsConstructor
public class AuthTokenService {

    private final JwtTokenService jwtTokenService;
    private final RefreshTokenStore refreshTokenStore;
    private final AuthProperties properties;

    public TokenPair issue(AuthenticatedMember member) {
        String refreshJti = UUID.randomUUID().toString();
        String refreshToken = jwtTokenService.createRefreshToken(member, refreshJti);
        refreshTokenStore.save(member.memberId(), refreshJti, properties.refreshTtl());
        String accessToken =
                jwtTokenService.createAccessToken(member, UUID.randomUUID().toString());
        return new TokenPair(accessToken, refreshToken, member.role());
    }

    public TokenPair refresh(String refreshToken) {
        JwtTokenService.RefreshClaims claims = jwtTokenService.parseRefreshToken(refreshToken);
        // 지우기가 곧 검사다. 같은 토큰으로 동시에 재발급하면 먼저 지운 쪽만 새 쌍을 받는다
        if (!refreshTokenStore.remove(claims.member().memberId(), claims.jti())) {
            throw new BusinessException(ErrorCode.AUTH_REFRESH_INVALID);
        }
        return issue(claims.member());
    }

    public void logout(long memberId) {
        refreshTokenStore.removeAll(memberId);
    }
}

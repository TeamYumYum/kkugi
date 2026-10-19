package com.ssafy.kkugi.global.security;

import com.ssafy.kkugi.global.security.jwt.JwtClaims;
import org.springframework.core.convert.converter.Converter;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.stereotype.Component;

/**
 * 검증이 끝난 액세스 토큰을 {@link MemberAuthenticationToken}으로 바꾼다. 리소스 서버의 jwtAuthenticationConverter로 등록한다.
 *
 * <p>서명은 맞지만 클레임 모양이 다른 토큰({@code sub}가 숫자가 아니거나 {@code role}이 없음)은 인증 실패로 다뤄 401이 되게 한다. 일반 예외로
 * 흘리면 500을 거쳐 오류 페이지 재진입이 일어난다.
 */
@Component
public class MemberJwtAuthenticationConverter
        implements Converter<Jwt, AbstractAuthenticationToken> {

    @Override
    public AbstractAuthenticationToken convert(Jwt jwt) {
        try {
            long memberId = Long.parseLong(jwt.getSubject());
            String roleClaim = jwt.getClaimAsString(JwtClaims.ROLE);
            if (roleClaim == null) {
                throw new InvalidBearerTokenException("토큰에 역할 클레임이 없다");
            }
            MemberRole role = MemberRole.valueOf(roleClaim);
            return new MemberAuthenticationToken(new AuthenticatedMember(memberId, role), jwt);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new InvalidBearerTokenException("토큰 클레임이 올바르지 않다", e);
        }
    }
}

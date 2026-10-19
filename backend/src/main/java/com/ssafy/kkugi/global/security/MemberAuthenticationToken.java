package com.ssafy.kkugi.global.security;

import java.util.List;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

/** 액세스 토큰에서 만든 인증 객체. principal은 {@link AuthenticatedMember}, credentials는 원본 {@link Jwt}다. */
public final class MemberAuthenticationToken extends AbstractAuthenticationToken {

    private final AuthenticatedMember principal;
    private final transient Jwt jwt;

    public MemberAuthenticationToken(AuthenticatedMember principal, Jwt jwt) {
        super(List.of(new SimpleGrantedAuthority(principal.role().authority())));
        this.principal = principal;
        this.jwt = jwt;
        setAuthenticated(true);
    }

    @Override
    public Object getCredentials() {
        return jwt;
    }

    @Override
    public AuthenticatedMember getPrincipal() {
        return principal;
    }

    @Override
    public String getName() {
        return String.valueOf(principal.memberId());
    }
}

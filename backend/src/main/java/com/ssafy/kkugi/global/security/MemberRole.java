package com.ssafy.kkugi.global.security;

/**
 * 회원 역할. 토큰의 {@code role} 클레임과 {@code member.role} 컬럼(ERD 2장)에 같은 이름으로 들어간다. 권한은 {@code ROLE_} 접두사를
 * 붙여 만든다(docs/design/auth.md 5.2절).
 */
public enum MemberRole {
    USER,
    ADMIN;

    public String authority() {
        return "ROLE_" + name();
    }
}

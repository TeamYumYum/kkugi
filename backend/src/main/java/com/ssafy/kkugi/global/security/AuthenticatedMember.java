package com.ssafy.kkugi.global.security;

/**
 * 인증된 회원. 리소스 서버가 액세스 토큰에서 만들어 principal로 두고, 컨트롤러는 {@code @AuthenticationPrincipal
 * AuthenticatedMember}로 받는다. memberId를 경로·본문·쿼리로 받지 않는다(API 규약 2장).
 *
 * @param memberId 회원 ID. 토큰의 {@code sub}
 * @param role 역할. 토큰의 {@code role}
 */
public record AuthenticatedMember(Long memberId, MemberRole role) {}

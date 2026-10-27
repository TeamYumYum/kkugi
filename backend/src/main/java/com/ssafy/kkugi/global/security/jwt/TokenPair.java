package com.ssafy.kkugi.global.security.jwt;

import com.ssafy.kkugi.global.security.MemberRole;

/**
 * 로그인·재발급이 돌려주는 토큰 쌍.
 *
 * @param accessToken 액세스 토큰. 보호 API에 {@code Authorization: Bearer}로 보낸다
 * @param refreshToken 리프레시 토큰. {@code POST /api/v1/auth/refresh}에만 쓴다
 * @param role 두 토큰에 담은 역할. 웹이 화면을 가르는 데 쓴다(S15P31E101-266). 서버는 요청마다 토큰의 역할을 다시 확인한다
 */
public record TokenPair(String accessToken, String refreshToken, MemberRole role) {}

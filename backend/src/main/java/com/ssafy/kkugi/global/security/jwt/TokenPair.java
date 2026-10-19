package com.ssafy.kkugi.global.security.jwt;

/**
 * 로그인·재발급이 돌려주는 토큰 쌍.
 *
 * @param accessToken 액세스 토큰. 보호 API에 {@code Authorization: Bearer}로 보낸다
 * @param refreshToken 리프레시 토큰. {@code POST /api/v1/auth/refresh}에만 쓴다
 */
public record TokenPair(String accessToken, String refreshToken) {}

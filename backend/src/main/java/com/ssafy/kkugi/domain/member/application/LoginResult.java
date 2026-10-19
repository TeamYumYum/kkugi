package com.ssafy.kkugi.domain.member.application;

import com.ssafy.kkugi.global.security.jwt.TokenPair;

/**
 * 로그인 결과. application 전용 결과라 응답 DTO를 모른다(ADR-0021). 컨트롤러가 {@code LoginResponse}로 바꾼다.
 *
 * @param memberId 로그인한 회원
 * @param onboarded 온보딩을 마쳤는가. 폰이 홈과 온보딩 화면을 가른다(REQ-MEMBER-07)
 * @param tokens 발급한 토큰 쌍
 */
public record LoginResult(Long memberId, boolean onboarded, TokenPair tokens) {}

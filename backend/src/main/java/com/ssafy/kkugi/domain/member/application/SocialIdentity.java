package com.ssafy.kkugi.domain.member.application;

import com.ssafy.kkugi.domain.member.model.SocialProvider;

/**
 * provider가 확인해 준 신원. 회원을 찾거나 만드는 키는 {@code (provider, providerUserId)}다(ERD 2장 유일 제약).
 *
 * @param provider 소셜 제공자
 * @param providerUserId provider 안의 사용자 ID. 카카오는 회원 번호, 구글은 {@code sub}
 * @param email provider가 주면 저장한다. 동의하지 않으면 null
 */
public record SocialIdentity(SocialProvider provider, String providerUserId, String email) {}

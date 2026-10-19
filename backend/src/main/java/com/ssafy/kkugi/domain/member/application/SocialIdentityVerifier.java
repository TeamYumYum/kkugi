package com.ssafy.kkugi.domain.member.application;

import com.ssafy.kkugi.domain.member.model.SocialProvider;

/**
 * 폰 SDK가 받은 provider 토큰이 진짜인지 provider에 확인하고 신원을 돌려준다(docs/design/auth.md 5.1절). 로그인 유스케이스가 소유한
 * 포트이고, 구현은 공통 {@code infrastructure/oauth}에 provider마다 하나다(ADR-0021).
 */
public interface SocialIdentityVerifier {

    SocialProvider provider();

    /**
     * @param providerToken 카카오는 액세스 토큰, 구글은 ID 토큰
     * @throws com.ssafy.kkugi.global.error.BusinessException 토큰이 유효하지 않으면 {@code
     *     AUTH_SOCIAL_TOKEN_INVALID}
     */
    SocialIdentity verify(String providerToken);
}

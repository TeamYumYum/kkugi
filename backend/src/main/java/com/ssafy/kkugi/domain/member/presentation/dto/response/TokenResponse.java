package com.ssafy.kkugi.domain.member.presentation.dto.response;

import com.ssafy.kkugi.global.security.jwt.TokenPair;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 재발급 응답(docs/design/auth.md 5.3절). 이전 리프레시 토큰은 더 쓸 수 없다.
 *
 * @param accessToken 새 액세스 토큰
 * @param refreshToken 새 리프레시 토큰
 */
public record TokenResponse(
        @Schema(description = "액세스 토큰(30분)", requiredMode = Schema.RequiredMode.REQUIRED)
                String accessToken,
        @Schema(description = "리프레시 토큰(14일, 재발급 시 갱신)", requiredMode = Schema.RequiredMode.REQUIRED)
                String refreshToken) {

    public static TokenResponse from(TokenPair tokens) {
        return new TokenResponse(tokens.accessToken(), tokens.refreshToken());
    }
}

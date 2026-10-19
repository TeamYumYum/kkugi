package com.ssafy.kkugi.domain.member.presentation.dto.response;

import com.ssafy.kkugi.global.security.jwt.TokenPair;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 로그인 응답(docs/design/auth.md 5.1절).
 *
 * @param accessToken 액세스 토큰. 보호 API에 {@code Authorization: Bearer}로 보낸다
 * @param refreshToken 리프레시 토큰. 재발급에만 쓴다
 * @param onboarded 온보딩을 마쳤는가. false면 온보딩 화면으로 간다(REQ-MEMBER-07)
 */
public record LoginResponse(
        @Schema(description = "액세스 토큰(30분)", requiredMode = Schema.RequiredMode.REQUIRED)
                String accessToken,
        @Schema(description = "리프레시 토큰(14일, 재발급 시 갱신)", requiredMode = Schema.RequiredMode.REQUIRED)
                String refreshToken,
        @Schema(description = "온보딩 완료 여부", requiredMode = Schema.RequiredMode.REQUIRED)
                boolean onboarded) {

    public static LoginResponse of(TokenPair tokens, boolean onboarded) {
        return new LoginResponse(tokens.accessToken(), tokens.refreshToken(), onboarded);
    }
}

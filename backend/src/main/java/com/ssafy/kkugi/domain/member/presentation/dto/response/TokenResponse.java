package com.ssafy.kkugi.domain.member.presentation.dto.response;

import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.TokenPair;
import io.swagger.v3.oas.annotations.media.Schema;

/**
 * 재발급 응답(docs/design/auth.md 5.3절). 이전 리프레시 토큰은 더 쓸 수 없다.
 *
 * @param accessToken 새 액세스 토큰
 * @param refreshToken 새 리프레시 토큰
 * @param role 리프레시 토큰에 담긴 역할. 서버는 늘 채우지만 계약에서는 선택 칸이다(S15P31E101-266)
 */
public record TokenResponse(
        @Schema(description = "액세스 토큰(30분)", requiredMode = Schema.RequiredMode.REQUIRED)
                String accessToken,
        @Schema(description = "리프레시 토큰(14일, 재발급 시 갱신)", requiredMode = Schema.RequiredMode.REQUIRED)
                String refreshToken,
        @Schema(description = "회원의 역할. 서버는 늘 채운다. 이 칸이 없는 이전 응답도 읽을 수 있게 선택 칸으로 둔다")
                MemberRole role) {

    public static TokenResponse from(TokenPair tokens) {
        return new TokenResponse(tokens.accessToken(), tokens.refreshToken(), tokens.role());
    }
}

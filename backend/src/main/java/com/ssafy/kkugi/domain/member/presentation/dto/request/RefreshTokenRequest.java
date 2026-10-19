package com.ssafy.kkugi.domain.member.presentation.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/**
 * @param refreshToken 로그인이나 이전 재발급에서 받은 리프레시 토큰
 */
public record RefreshTokenRequest(
        @Schema(description = "리프레시 토큰", requiredMode = Schema.RequiredMode.REQUIRED) @NotBlank
                String refreshToken) {}

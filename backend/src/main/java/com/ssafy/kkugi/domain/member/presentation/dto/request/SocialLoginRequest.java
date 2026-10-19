package com.ssafy.kkugi.domain.member.presentation.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/**
 * @param providerToken 폰 SDK가 받은 provider 토큰. 카카오는 액세스 토큰, 구글은 ID 토큰
 */
public record SocialLoginRequest(
        @Schema(
                        description = "폰 SDK가 받은 provider 토큰. 카카오는 액세스 토큰, 구글은 ID 토큰",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                @NotBlank
                String providerToken) {}

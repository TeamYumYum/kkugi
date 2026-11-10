package com.ssafy.kkugi.domain.coaching.presentation;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

public record NutritionChatRequest(
        @NotBlank
                @Schema(
                        description = "영양 질문. 양 끝 공백 제거 후 1~1000 Unicode 문자",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        minLength = 1,
                        maxLength = 1000)
                String question) {}

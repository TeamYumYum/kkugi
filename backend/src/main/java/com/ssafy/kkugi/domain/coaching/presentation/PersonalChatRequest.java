package com.ssafy.kkugi.domain.coaching.presentation;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import tools.jackson.databind.annotation.JsonDeserialize;

@JsonDeserialize(using = PersonalChatRequestReader.class)
public record PersonalChatRequest(
        @NotBlank
                @Schema(
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        minLength = 1,
                        maxLength = 1000,
                        description = "양 끝 공백을 제거한 현재 질문")
                String question,
        @Schema(
                        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
                        nullable = true,
                        minLength = 1,
                        maxLength = 1000,
                        description = "같은 화면의 직전 질문 한 건")
                String previousQuestion) {}

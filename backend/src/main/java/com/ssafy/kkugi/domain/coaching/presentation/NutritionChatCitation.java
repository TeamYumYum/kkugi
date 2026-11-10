package com.ssafy.kkugi.domain.coaching.presentation;

import io.swagger.v3.oas.annotations.media.Schema;

public record NutritionChatCitation(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String evidenceId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String documentId,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String version,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String title,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String sourceUrl,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String quote) {}

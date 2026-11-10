package com.ssafy.kkugi.domain.coaching.presentation;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** OpenAPI describes the JSON data of an SSE event; the event name is outside JSON. */
@Schema(
        description =
                "SSE data. claim: seq/text/citations; done: status/claimCount/clarification/pipelineVersion; error: code/message/lastSeq. 이벤트별 나머지 필드는 생략된다.")
public record NutritionChatEvent(
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) String messageId,
        @Schema(nullable = true, description = "claim 순번, 1부터 연속") Integer seq,
        @Schema(nullable = true) String text,
        @Schema(nullable = true) List<NutritionChatCitation> citations,
        @Schema(nullable = true) NutritionChatStatus status,
        @Schema(nullable = true) Integer claimCount,
        @Schema(nullable = true) String clarification,
        @Schema(nullable = true) String pipelineVersion,
        @Schema(nullable = true) String code,
        @Schema(nullable = true) String message,
        @Schema(nullable = true) Integer lastSeq) {}

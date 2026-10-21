package com.ssafy.kkugi.domain.meal.presentation.dto.request;

import com.ssafy.kkugi.domain.meal.application.MealSaveCommand;
import com.ssafy.kkugi.domain.meal.model.MealType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 식사 저장 요청(REQ-MEAL-06·07·13). 정의하지 않은 필드는 무시한다(Spring Boot의 Jackson 기본 동작). 시각·항목 규칙과 이름 형식은 서버가
 * 다시 확인한다(docs/design/models/meal.md 1.1).
 */
public record MealSaveRequest(
        @Schema(
                        description = "폰이 저장 화면을 열 때 만든 식사 ID(UUID). 같은 화면의 재시도와 수정에 같은 값을 쓴다",
                        example = "0b7e3c2a-5f1d-4c8e-9a6b-2d4f8e1c7a90",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                @NotNull
                String clientUuid,
        @Schema(
                        description = "저장 순번. 같은 화면에서 보낼 내용이 바뀔 때마다 1씩 올리고, 같은 내용의 재시도는 같은 값을 쓴다",
                        example = "1",
                        minimum = "1",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                @NotNull
                @Min(1)
                Integer clientRevision,
        @Schema(
                        description = "식사한 시각. 오프셋이 있는 ISO-8601이며 한국 시간 오늘 0시부터 지금까지",
                        example = "2026-10-20T12:30:00+09:00",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                @NotNull
                OffsetDateTime eatenAt,
        @Schema(description = "식사 구분", requiredMode = Schema.RequiredMode.REQUIRED) @NotNull
                MealType mealType,
        @Schema(
                        description = "음식 목록에 없는 음식. 하나 이상이며 양과 영양은 0으로 저장한다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                List<@NotNull MealItemRequest> items) {

    /** {@code items}가 없으면 빈 목록으로 넘겨 {@code MEAL_ITEM_REQUIRED}가 나게 한다. */
    public MealSaveCommand toCommand(long memberId) {
        List<String> foodNames =
                items == null ? List.of() : items.stream().map(MealItemRequest::foodName).toList();
        return new MealSaveCommand(
                memberId, clientUuid, clientRevision, eatenAt, mealType, foodNames);
    }

    /** 음식 목록에 없는 음식 하나. */
    public record MealItemRequest(
            @Schema(
                            description = "음식 이름. 앞뒤 공백을 지운 뒤 1자 이상 50자 이하",
                            example = "할머니 손만두",
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    String foodName) {}
}

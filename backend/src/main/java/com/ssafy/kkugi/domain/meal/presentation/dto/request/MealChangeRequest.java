package com.ssafy.kkugi.domain.meal.presentation.dto.request;

import com.ssafy.kkugi.domain.meal.application.MealChangeCommand;
import com.ssafy.kkugi.domain.meal.application.MealItemCommand;
import com.ssafy.kkugi.domain.meal.model.MealType;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 오늘 식사 수정 요청(REQ-MEAL-09). 고칠 수 있는 내용 전체를 보내고 항목 목록은 통째로 바뀐다. 정의하지 않은 필드는 무시한다(Spring Boot의
 * Jackson 기본 동작). 시각·항목 규칙과 이름 형식은 서버가 다시 확인한다(docs/design/models/meal.md 1.1).
 */
public record MealChangeRequest(
        @Schema(
                        description = "식사한 시각. 오프셋이 있는 ISO-8601이며 한국 시간 오늘 0시부터 지금까지",
                        example = "2026-10-20T12:30:00+09:00",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                @NotNull
                OffsetDateTime eatenAt,
        @Schema(description = "식사 구분", requiredMode = Schema.RequiredMode.REQUIRED) @NotNull
                MealType mealType,
        @Schema(
                        description = "고친 뒤의 음식 전체. 음식 목록의 음식은 foodId와 grams, 직접 입력은 foodName만 보낸다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                List<@NotNull @Valid MealItemRequest> items) {

    /** {@code items}가 없으면 빈 목록으로 넘겨 {@code MEAL_ITEM_REQUIRED}가 나게 한다. */
    public MealChangeCommand toCommand(long memberId, long mealId, long expectedVersion) {
        List<MealItemCommand> itemCommands =
                items == null ? List.of() : items.stream().map(MealItemRequest::toCommand).toList();
        return new MealChangeCommand(
                memberId, mealId, eatenAt, mealType, itemCommands, expectedVersion);
    }
}

package com.ssafy.kkugi.domain.meal.presentation.dto.response;

import com.ssafy.kkugi.domain.meal.application.MealVersionConflictException;
import io.swagger.v3.oas.annotations.media.Schema;

/** 버전 충돌(409 {@code MEAL_VERSION_CONFLICT})일 때 클라이언트가 다시 읽지 않고도 현재 상태를 알 수 있게 담는 본문. */
public record MealVersionConflictResponse(
        @Schema(
                        description = "지금 식사 버전",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "3")
                long version,
        @Schema(description = "지운 식사인지", requiredMode = Schema.RequiredMode.REQUIRED)
                boolean deleted,
        @Schema(
                        description = "지우지 않았으면 현재 식사. 지운 식사면 null",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.NOT_REQUIRED)
                ChangedMealResponse meal) {

    public static MealVersionConflictResponse from(MealVersionConflictException exception) {
        return new MealVersionConflictResponse(
                exception.version(),
                exception.deleted(),
                exception.current() == null ? null : ChangedMealResponse.from(exception.current()));
    }
}

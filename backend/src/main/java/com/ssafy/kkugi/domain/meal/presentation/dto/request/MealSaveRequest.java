package com.ssafy.kkugi.domain.meal.presentation.dto.request;

import com.ssafy.kkugi.domain.meal.application.MealItemCommand;
import com.ssafy.kkugi.domain.meal.application.MealSaveCommand;
import com.ssafy.kkugi.domain.meal.model.MealType;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

/** 식사 저장 요청. 정의하지 않은 필드는 무시하고, 항목의 조합은 서버가 확인한다. */
public record MealSaveRequest(
        @Schema(description = "폰이 만든 식사 UUID", requiredMode = Schema.RequiredMode.REQUIRED) @NotNull
                String clientUuid,
        @Schema(
                        description = "내용이 바뀔 때마다 올리는 저장 순번",
                        minimum = "1",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                @NotNull
                @Min(1)
                Integer clientRevision,
        @Schema(
                        description = "오프셋이 있는 식사 시각",
                        example = "2026-10-20T12:30:00+09:00",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                @NotNull
                OffsetDateTime eatenAt,
        @Schema(description = "식사 구분", requiredMode = Schema.RequiredMode.REQUIRED) @NotNull
                MealType mealType,
        @Schema(
                        description = "사진 식사면 자기 사진 인식 ID. 실패한 인식도 연결할 수 있다",
                        implementation = Long.class,
                        nullable = true,
                        requiredMode = Schema.RequiredMode.NOT_REQUIRED)
                BigDecimal photoRecognitionId,
        @Schema(
                        description = "음식 항목. 목록 음식과 직접 입력을 섞을 수 있다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                List<@NotNull @Valid MealItemRequest> items,
        @Schema(
                        description = "마지막 끼니 카드에서 시작한 기록 여부. 생략하면 false",
                        defaultValue = "false",
                        requiredMode = Schema.RequiredMode.NOT_REQUIRED)
                Boolean fromLastMealCard) {

    public MealSaveCommand toCommand(long memberId) {
        List<MealItemCommand> commands =
                items == null ? List.of() : items.stream().map(MealItemRequest::toCommand).toList();
        return new MealSaveCommand(
                memberId,
                clientUuid,
                clientRevision,
                eatenAt,
                mealType,
                exactPhotoId(photoRecognitionId),
                commands,
                Boolean.TRUE.equals(fromLastMealCard));
    }

    private static Long exactPhotoId(BigDecimal value) {
        if (value == null) {
            return null;
        }
        try {
            long id = value.longValueExact();
            if (id > 0) {
                return id;
            }
        } catch (ArithmeticException ignored) {
            // INVALID_INPUT below also covers values outside the long range.
        }
        throw new BusinessException(ErrorCode.INVALID_INPUT, "사진 인식 ID는 양의 정수여야 한다");
    }
}

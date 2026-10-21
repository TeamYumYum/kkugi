package com.ssafy.kkugi.domain.meal.presentation.dto.request;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;

/**
 * 날짜별 식사 목록 조건(GET /api/v1/meals의 쿼리). 날짜는 필수이며, 없거나 정확히 yyyy-MM-dd가 아니면 400 INVALID_INPUT이다. 뒤에 붙은
 * 오프셋({@code Z}, {@code +09:00})도 형식 오류다. 조회할 수 있는 범위는 {@code MealQueryService}가 검사한다.
 *
 * @param date 한국 시간 기준 날짜
 */
public record DailyMealsRequest(
        @Schema(
                        description = "식사한 날짜(한국 시간). yyyy-MM-dd, 1000-01-01부터 9999-12-30까지",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "2026-10-20")
                @NotNull
                @DateTimeFormat(pattern = "yyyy-MM-dd")
                LocalDate date) {}

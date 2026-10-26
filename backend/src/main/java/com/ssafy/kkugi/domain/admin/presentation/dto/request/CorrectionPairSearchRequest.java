package com.ssafy.kkugi.domain.admin.presentation.dto.request;

import com.ssafy.kkugi.domain.meal.application.CorrectionPairFilter;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import java.math.BigDecimal;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;

/**
 * 검수 목록 조건(GET /api/v1/admin/correction-pairs의 쿼리, REQ-ADMIN-03). 모든 값은 생략할 수 있고, 생략하면 그 조건으로 거르지
 * 않는다. 형식 오류, 범위를 벗어난 값, 뒤집힌 기간·신뢰도 범위는 400 INVALID_INPUT이다.
 *
 * @param page 0부터. 없으면 0. offset이 int를 넘지 않도록 상한을 둔다
 * @param size 1-100. 없으면 20(API 규약 4장, Q-ADMIN-03)
 */
public record CorrectionPairSearchRequest(
        @Schema(
                        description = "식사한 날짜(한국 시간)의 시작. 포함. yyyy-MM-dd",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
                        example = "2026-10-20")
                @DateTimeFormat(pattern = "yyyy-MM-dd")
                LocalDate from,
        @Schema(
                        description = "식사한 날짜(한국 시간)의 끝. 포함. yyyy-MM-dd",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
                        example = "2026-10-22")
                @DateTimeFormat(pattern = "yyyy-MM-dd")
                LocalDate to,
        @Schema(
                        description = "회원이 고친 쌍만(true) 또는 고치지 않은 쌍만(false). 없으면 둘 다",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.NOT_REQUIRED)
                Boolean corrected,
        @Schema(
                        description = "후보나 지금 항목의 음식 이름에 들어 있는 글자. 앞뒤 공백과 영문 대소문자를 무시한다. 100자 이하",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
                        example = "김치")
                String foodName,
        @Schema(
                        description = "예측한 모델의 버전. 같은 값만",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
                        example = "3")
                String modelVersion,
        @Schema(
                        description = "첫 번째 후보 신뢰도의 하한. 포함. 0-1",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
                        minimum = "0",
                        maximum = "1",
                        example = "0.5")
                BigDecimal minConfidence,
        @Schema(
                        description = "첫 번째 후보 신뢰도의 상한. 포함. 0-1",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
                        minimum = "0",
                        maximum = "1",
                        example = "0.9")
                BigDecimal maxConfidence,
        @Schema(
                        description = "페이지 번호. 0부터",
                        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
                        defaultValue = "0",
                        minimum = "0",
                        maximum = "10000")
                @Min(0)
                @Max(MAX_PAGE)
                Integer page,
        @Schema(
                        description = "페이지 크기",
                        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
                        defaultValue = "20",
                        minimum = "1",
                        maximum = "100")
                @Min(1)
                @Max(100)
                Integer size) {

    private static final int MAX_PAGE = 10_000;
    private static final int DEFAULT_SIZE = 20;

    public CorrectionPairSearchRequest {
        page = page == null ? 0 : page;
        size = size == null ? DEFAULT_SIZE : size;
    }

    /** 기간·신뢰도 범위 검사는 Meal의 필터가 한다. */
    public CorrectionPairFilter toFilter() {
        return new CorrectionPairFilter(
                from, to, corrected, foodName, modelVersion, minConfidence, maxConfidence);
    }
}

package com.ssafy.kkugi.domain.admin.presentation.dto.request;

import com.ssafy.kkugi.domain.meal.application.CorrectionPairFilter;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;

/**
 * 검수 현황 조건(GET /api/v1/admin/correction-pairs/stats의 쿼리, REQ-ADMIN-08). 모든 값은 생략할 수 있고, 생략하면 그 조건으로
 * 거르지 않는다. 형식 오류와 뒤집힌 기간은 400 INVALID_INPUT이다.
 */
public record CorrectionPairStatsRequest(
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
                        description = "예측한 모델의 버전. 같은 값만",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.NOT_REQUIRED,
                        example = "3")
                String modelVersion) {

    /** 기간 검사는 Meal의 필터가 한다. */
    public CorrectionPairFilter toFilter() {
        return new CorrectionPairFilter(from, to, null, null, modelVersion, null, null);
    }
}

package com.ssafy.kkugi.domain.coaching.presentation;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import org.springframework.format.annotation.DateTimeFormat;

/**
 * 체중 기록 목록 조건(GET /api/v1/weight-records의 쿼리). 두 날짜 모두 필수이고 양 끝을 포함하며, 기간은 최대 366일이다. 어기면 400
 * INVALID_INPUT.
 *
 * @param from 시작 날짜(포함)
 * @param to 끝 날짜(포함)
 */
public record WeightRecordListRequest(
        @Schema(
                        description = "시작 날짜(포함). yyyy-MM-dd",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "2026-10-01")
                @NotNull
                @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                LocalDate from,
        @Schema(
                        description = "끝 날짜(포함). yyyy-MM-dd. 시작 날짜부터 366일 안",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "2026-10-31")
                @NotNull
                @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                LocalDate to) {

    static final int MAX_DAYS = 366;

    /** from이 to보다 늦거나 기간이 366일을 넘으면 false. 날짜가 비면 @NotNull이 따로 걸러 낸다. */
    @Schema(hidden = true)
    @AssertTrue(message = "기간은 시작 날짜부터 366일 안이어야 한다")
    public boolean isValidRange() {
        if (from == null || to == null) {
            return true;
        }
        return !from.isAfter(to) && ChronoUnit.DAYS.between(from, to) < MAX_DAYS;
    }
}

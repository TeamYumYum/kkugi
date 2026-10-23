package com.ssafy.kkugi.domain.workout.presentation;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import org.springframework.format.annotation.DateTimeFormat;

/**
 * 일정 목록 조건(GET /api/v1/workout-schedules의 쿼리). 두 날짜 모두 필수이고 양 끝을 포함한다. 누락·형식 오류·from이 to보다 늦으면 400
 * INVALID_INPUT이고, 366일 상한은 조회 서비스가 WORKOUT_SCHEDULE_INVALID로 거절한다.
 *
 * @param from 시작 날짜(포함)
 * @param to 끝 날짜(포함)
 */
public record WorkoutScheduleListRequest(
        @Schema(
                        description = "시작 날짜(포함). yyyy-MM-dd. 오늘 이상이어야 한다는 제한은 없다",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "2026-10-20")
                @NotNull
                @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                LocalDate from,
        @Schema(
                        description = "끝 날짜(포함). yyyy-MM-dd. 시작 날짜부터 366일 안",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "2026-10-26")
                @NotNull
                @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                LocalDate to) {

    /** from이 to보다 늦으면 false. 날짜가 비면 @NotNull이 따로 걸러 낸다. */
    @Schema(hidden = true)
    @AssertTrue(message = "시작 날짜는 끝 날짜보다 늦을 수 없다")
    public boolean isOrdered() {
        return from == null || to == null || !from.isAfter(to);
    }
}

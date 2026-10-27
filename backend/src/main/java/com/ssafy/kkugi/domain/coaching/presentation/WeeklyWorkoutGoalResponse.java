package com.ssafy.kkugi.domain.coaching.presentation;

import com.ssafy.kkugi.domain.coaching.application.WeeklyWorkoutGoalView;
import com.ssafy.kkugi.domain.coaching.application.WeeklyWorkoutTarget;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;

/** 주간 운동 목표. 정한 적이 없으면 {@code configured=false}이고 두 주는 null이다. */
public record WeeklyWorkoutGoalResponse(
        @Schema(
                        description = "목표를 정한 적이 있는가. 거짓이면 폰은 목표 설정을 안내한다",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "true")
                boolean configured,
        @Schema(
                        description = "이번 주에 적용되는 목표. 정한 적이 없으면 null",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        nullable = true)
                Week thisWeek,
        @Schema(
                        description = "다음 주에 적용될 목표. 이번 주에 바꾼 값이 있으면 그 값이다. 정한 적이 없으면 null",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        nullable = true)
                Week nextWeek) {

    /** 한 주의 목표. */
    @Schema(name = "WeeklyWorkoutGoalWeek")
    public record Week(
            @Schema(
                            description = "그 주의 월요일. yyyy-MM-dd, 한국 시간 기준",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "2026-10-26")
                    LocalDate weekStartDate,
            @Schema(
                            description = "그 주의 목표 횟수(1~7). 처음 정한 주는 1이다",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "1")
                    int targetCount,
            @Schema(
                            description = "처음 목표를 정한 주인가. 그 주는 운동 1회로 달성한다",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "true")
                    boolean firstWeek) {

        static Week from(WeeklyWorkoutTarget target) {
            return target == null
                    ? null
                    : new Week(target.weekStartDate(), target.targetCount(), target.firstWeek());
        }
    }

    public static WeeklyWorkoutGoalResponse from(WeeklyWorkoutGoalView view) {
        return new WeeklyWorkoutGoalResponse(
                view.configured(), Week.from(view.thisWeek()), Week.from(view.nextWeek()));
    }
}

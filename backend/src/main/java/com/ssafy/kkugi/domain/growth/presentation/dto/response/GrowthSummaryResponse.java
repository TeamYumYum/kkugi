package com.ssafy.kkugi.domain.growth.presentation.dto.response;

import com.ssafy.kkugi.domain.growth.application.GrowthSummary;
import com.ssafy.kkugi.domain.growth.model.Streak;
import com.ssafy.kkugi.domain.growth.model.StreakEntry;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.List;

/**
 * 내 성장 결과(REQ-GROWTH-11). 성장 기록이 없으면 {@code started}가 false이고 두 스트릭은 0이다. 닉네임과 이번 주 운동 횟수·목표는
 * Growth의 값이 아니라 넣지 않는다(플랜 S15P31E101-143 범위 밖).
 */
public record GrowthSummaryResponse(
        @Schema(
                        description = "꾸기를 받았는지. 온보딩을 마쳐 성장 기록이 있으면 true",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                boolean started,
        @Schema(
                        description = "성장 시작일(한국 시간). 꾸기를 받기 전이면 null",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "2026-09-28")
                LocalDate startedOn,
        @Schema(
                        description = "식단 스트릭",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                DietStreakResponse diet,
        @Schema(
                        description = "운동 스트릭",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                WorkoutStreakResponse workout) {

    public static GrowthSummaryResponse from(GrowthSummary summary) {
        return new GrowthSummaryResponse(
                summary.started(),
                summary.startedOn(),
                DietStreakResponse.of(summary.diet(), summary.dietThisWeek()),
                WorkoutStreakResponse.from(summary.workout()));
    }

    /** 식단 스트릭. 하루 목표를 달성한 날이 이어진 일수다(REQ-GROWTH-06·07). */
    public record DietStreakResponse(
            @Schema(
                            description = "지금 이어지고 있는 일수",
                            nullable = false,
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "5")
                    int currentDays,
            @Schema(
                            description = "가장 길었던 일수. 보여 줄지는 화면이 정한다(Q-GROWTH-05)",
                            nullable = false,
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "5")
                    int longestDays,
            @Schema(
                            description = "가장 늦게 판정된 날짜. 판정이 하나도 없으면 null",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "2026-10-20")
                    LocalDate lastJudgedOn,
            @Schema(
                            description =
                                    "이번 주(한국 시간 월요일부터 오늘까지) 판정이 끝난 날의 결과. 날짜순. 판정이 없는 날은 넣지 않는다",
                            nullable = false,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    List<DayResultResponse> thisWeek) {

        static DietStreakResponse of(Streak streak, List<StreakEntry> thisWeek) {
            return new DietStreakResponse(
                    streak.getCurrent(),
                    streak.getLongest(),
                    streak.getLastJudgedOn(),
                    thisWeek.stream().map(DayResultResponse::from).toList());
        }
    }

    /** 하루 목표 판정 결과 하나. */
    public record DayResultResponse(
            @Schema(
                            description = "판정한 날짜(한국 시간)",
                            nullable = false,
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "2026-10-19")
                    LocalDate date,
            @Schema(
                            description = "하루 목표를 달성했는지",
                            nullable = false,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    boolean achieved) {

        static DayResultResponse from(StreakEntry entry) {
            return new DayResultResponse(entry.on(), entry.achieved());
        }
    }

    /** 운동 스트릭. 주간 운동 목표를 채운 주가 이어진 주수다(REQ-GROWTH-13). */
    public record WorkoutStreakResponse(
            @Schema(
                            description = "지금 이어지고 있는 주수",
                            nullable = false,
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "3")
                    int currentWeeks,
            @Schema(
                            description = "가장 길었던 주수. 보여 줄지는 화면이 정한다(Q-GROWTH-05)",
                            nullable = false,
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "3")
                    int longestWeeks,
            @Schema(
                            description = "가장 늦게 판정된 주의 시작 월요일. 판정이 하나도 없으면 null",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "2026-10-12")
                    LocalDate lastWeekStartDate) {

        static WorkoutStreakResponse from(Streak streak) {
            return new WorkoutStreakResponse(
                    streak.getCurrent(), streak.getLongest(), streak.getLastJudgedOn());
        }
    }
}

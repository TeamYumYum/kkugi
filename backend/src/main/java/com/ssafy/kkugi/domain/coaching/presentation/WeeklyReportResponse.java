package com.ssafy.kkugi.domain.coaching.presentation;

import com.ssafy.kkugi.domain.coaching.application.WeeklyReportView;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.CommentSource;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.DietLevel;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.Macro;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.WeightTrend;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.WorkoutLevel;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDate;

/** 주간 리포트(REQ-COACH-09). 값이 없는 칸은 빠지지 않고 null로 온다. 폰은 null을 "기록 없음"으로 보여 준다. */
public record WeeklyReportResponse(
        @Schema(
                        description = "리포트의 주 월요일. 알림의 weekStartDate와 같다",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "2026-11-09")
                LocalDate weekStartDate,
        @Schema(
                        description = "기간 시작일. 온보딩한 주는 온보딩일이고 그 밖은 주 월요일이다",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "2026-11-09")
                LocalDate periodStartDate,
        @Schema(
                        description = "기간 끝(그 주 일요일)",
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "2026-11-15")
                LocalDate periodEndDate,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Diet diet,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Nutrients nutrients,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Workout workout,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Weight weight,
        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Comment comment) {

    static WeeklyReportResponse from(WeeklyReportView view) {
        WeeklyReportContent content = view.content();
        WeeklyReportContent.Diet diet = content.diet();
        WeeklyReportContent.Nutrients nutrients = content.nutrients();
        WeeklyReportContent.Workout workout = content.workout();
        WeeklyReportContent.Weight weight = content.weight();
        WeeklyReportContent.Comment comment = content.comment();
        return new WeeklyReportResponse(
                view.weekStartDate(),
                view.periodStartDate(),
                view.periodEndDate(),
                new Diet(
                        diet.periodDays(),
                        diet.loggedDays(),
                        diet.achievedDays(),
                        diet.avgIntakeKcal(),
                        diet.avgTargetKcal(),
                        diet.level()),
                new Nutrients(
                        nutrients.carbRate(),
                        nutrients.proteinRate(),
                        nutrients.fatRate(),
                        nutrients.weakest()),
                new Workout(workout.countedCount(), workout.targetCount(), workout.level()),
                new Weight(weight.firstKg(), weight.lastKg(), weight.changeKg(), weight.trend()),
                new Comment(comment.text(), comment.source()));
    }

    /** 식단 항목. */
    @Schema(name = "WeeklyReportDiet")
    public record Diet(
            @Schema(
                            description = "기간 일수(1~7)",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "7")
                    int periodDays,
            @Schema(
                            description = "식사를 하나 이상 기록한 날 수",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "5")
                    int loggedDays,
            @Schema(
                            description = "하루 목표를 달성한 날 수",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "4")
                    int achievedDays,
            @Schema(
                            description = "기록한 날의 하루 평균 섭취 칼로리. 기록한 날이 없으면 null",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            nullable = true,
                            example = "1820")
                    Integer avgIntakeKcal,
            @Schema(
                            description = "기록한 날의 하루 평균 목표 칼로리. 없으면 null",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            nullable = true,
                            example = "1900")
                    Integer avgTargetKcal,
            @Schema(
                            description =
                                    "식단 라벨. 달성일/기간 0.7 이상 GOOD, 0.4 이상 FAIR, 그 밖 LOW, 기록한 날 없음 NO_RECORD",
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    DietLevel level) {}

    /** 영양소 항목. 달성률은 % 소수 첫째 자리다. */
    @Schema(name = "WeeklyReportNutrients")
    public record Nutrients(
            @Schema(
                            description = "탄수화물 평균 달성률(%). 계산할 날이 없으면 null",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            nullable = true,
                            example = "104.0")
                    BigDecimal carbRate,
            @Schema(
                            description = "단백질 평균 달성률(%). 계산할 날이 없으면 null",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            nullable = true,
                            example = "72.0")
                    BigDecimal proteinRate,
            @Schema(
                            description = "지방 평균 달성률(%). 계산할 날이 없으면 null",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            nullable = true,
                            example = "95.0")
                    BigDecimal fatRate,
            @Schema(
                            description = "달성률이 가장 낮고 90% 미만인 영양소. 없으면 null",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            nullable = true)
                    Macro weakest) {}

    /** 운동 항목. 그 주에 목표가 없으면 횟수는 null이고 level은 NO_GOAL이다. */
    @Schema(name = "WeeklyReportWorkout")
    public record Workout(
            @Schema(
                            description = "주간 운동 판정의 인정 횟수. 목표가 없던 주는 null",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            nullable = true,
                            example = "3")
                    Integer countedCount,
            @Schema(
                            description = "그 주의 목표 횟수. 목표가 없던 주는 null",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            nullable = true,
                            example = "4")
                    Integer targetCount,
            @Schema(description = "운동 라벨", requiredMode = Schema.RequiredMode.REQUIRED)
                    WorkoutLevel level) {}

    /** 체중 항목. */
    @Schema(name = "WeeklyReportWeight")
    public record Weight(
            @Schema(
                            description = "기간 안 첫 체중 기록(kg). 기록이 없으면 null",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            nullable = true,
                            example = "72.40")
                    BigDecimal firstKg,
            @Schema(
                            description = "기간 안 마지막 체중 기록(kg). 기록이 없으면 null",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            nullable = true,
                            example = "71.90")
                    BigDecimal lastKg,
            @Schema(
                            description = "마지막에서 첫 기록을 뺀 값(kg). 기록이 둘 미만이면 null",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            nullable = true,
                            example = "-0.50")
                    BigDecimal changeKg,
            @Schema(
                            description = "체중 라벨. 기록 둘 미만 NO_RECORD, 차이 0.2kg 미만 FLAT",
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    WeightTrend trend) {}

    /** 코멘트. 숫자를 쓰지 않는다. */
    @Schema(name = "WeeklyReportComment")
    public record Comment(
            @Schema(
                            description = "코멘트 문장. 두 문장 이하",
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "이번 주에는 식단 목표를 꼬박꼬박 지켰어요. 다음 주에는 단백질을 조금 더 챙겨 봐요.")
                    String text,
            @Schema(
                            description = "AI는 AI가 쓴 문장, FIXED는 정해 둔 문구",
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    CommentSource source) {}
}

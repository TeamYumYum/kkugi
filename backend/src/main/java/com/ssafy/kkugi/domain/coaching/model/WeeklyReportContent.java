package com.ssafy.kkugi.domain.coaching.model;

import java.math.BigDecimal;

/**
 * 주간 리포트의 내용(모델 문서 2.2 주간 리포트, S15P31E101-460 D2). 만든 때의 값을 그대로 보관하고 바꾸지 않는다. 항목에 값이 없으면 null이고, 폰은
 * "기록 없음"으로 보여 준다. {@code weekly_report.content} JSON과 조회 API 응답이 이 모양을 따른다.
 *
 * @param version 내용 형식 버전. 지금은 1
 */
public record WeeklyReportContent(
        int version,
        Diet diet,
        Nutrients nutrients,
        Workout workout,
        Weight weight,
        Comment comment) {

    public static final int VERSION = 1;

    /**
     * 식단 항목.
     *
     * @param periodDays 리포트 기간 일수(1~7). 온보딩한 주는 7보다 짧다
     * @param loggedDays 식사를 하나 이상 기록한 날 수
     * @param achievedDays 하루 목표를 달성으로 판정받은 날 수
     * @param avgIntakeKcal 기록한 날의 하루 평균 섭취 칼로리. 기록한 날이 없으면 null
     * @param avgTargetKcal 기록한 날의 하루 평균 목표 칼로리. 기록한 날에 하루 목표가 없으면 null
     */
    public record Diet(
            int periodDays,
            int loggedDays,
            int achievedDays,
            Integer avgIntakeKcal,
            Integer avgTargetKcal,
            DietLevel level) {}

    /**
     * 영양소 항목. 달성률은 기록한 날의 평균 섭취 g을 평균 목표 g으로 나눈 %이고 소수 첫째 자리다. 계산할 날이 없으면 모두 null이다.
     *
     * @param weakest 달성률이 가장 낮고 90% 미만인 영양소. 없으면 null
     */
    public record Nutrients(
            BigDecimal carbRate, BigDecimal proteinRate, BigDecimal fatRate, Macro weakest) {}

    /** 운동 항목. 그 주에 목표가 없으면 횟수가 null이고 {@link WorkoutLevel#NO_GOAL}이다. */
    public record Workout(Integer countedCount, Integer targetCount, WorkoutLevel level) {}

    /** 체중 항목. 기간 안 첫 기록과 마지막 기록이다. 차이는 기록이 둘 이상일 때만 있다. */
    public record Weight(
            BigDecimal firstKg, BigDecimal lastKg, BigDecimal changeKg, WeightTrend trend) {}

    /** 코멘트. AI가 쓴 문장이거나 정해 둔 문구다. 숫자를 쓰지 않는다(Q-COACH-14). */
    public record Comment(String text, CommentSource source) {}

    public enum DietLevel {
        GOOD,
        FAIR,
        LOW,
        NO_RECORD
    }

    public enum WorkoutLevel {
        ACHIEVED,
        MISSED,
        NO_GOAL
    }

    public enum WeightTrend {
        DOWN,
        UP,
        FLAT,
        NO_RECORD
    }

    public enum Macro {
        CARB,
        PROTEIN,
        FAT
    }

    public enum CommentSource {
        AI,
        FIXED
    }
}

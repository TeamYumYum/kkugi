package com.ssafy.kkugi.domain.growth.application;

import java.time.LocalDate;
import java.util.List;

/** 표시 범위의 저장 판정. 식단·주간 목표를 다시 판단하거나 운동 기록 날짜를 추측하지 않는다. */
public record GrowthPath(LocalDate from, LocalDate to, List<Day> days, List<Week> weeklyGoals) {

    public GrowthPath {
        days = List.copyOf(days);
        weeklyGoals = List.copyOf(weeklyGoals);
    }

    static GrowthPath empty() {
        return new GrowthPath(null, null, List.of(), List.of());
    }

    public record Day(LocalDate date, Boolean dietAchieved) {}

    public record Week(LocalDate weekStartDate, Boolean achieved, boolean recovered) {}
}

package com.ssafy.kkugi.domain.coaching.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.coaching.model.WeeklyReportCalculator.Day;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportCalculator.Figures;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportCalculator.WeightEntry;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportCalculator.WorkoutResult;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.DietLevel;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.Macro;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.WeightTrend;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.WorkoutLevel;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

// 플랜 S15P31E101-460 T3~T6. 평균은 기록한 날로만, 영양소 목표 g은 그날 목표와 비율로, 라벨은 D5 기준으로 정한다.
class WeeklyReportCalculatorTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 11, 9);
    private static final BigDecimal TARGET = new BigDecimal("1800");
    // 탄수화물 40%, 단백질 30%, 지방 30%. 목표 1800kcal -> 탄수 180g, 단백질 135g, 지방 60g
    private static final MacroRatio RATIO =
            new MacroRatio(new BigDecimal("40"), new BigDecimal("30"), new BigDecimal("30"));

    // T3
    @Test
    void 식단은_달성일을_세고_평균은_기록한_날로만_낸다() {
        List<Day> days = new ArrayList<>();
        // 5일 기록(1000·1500·2000·1800·1700kcal), 그중 4일 달성, 2일 기록 없음
        int[] kcals = {1000, 1500, 2000, 1800, 1700, 0, 0};
        Boolean[] achieved = {false, true, true, true, true, false, false};
        for (int i = 0; i < 7; i++) {
            days.add(
                    day(
                            MONDAY.plusDays(i),
                            kcals[i] > 0 ? 1 : 0,
                            kcals[i],
                            "0",
                            "0",
                            "0",
                            achieved[i]));
        }

        Figures figures = WeeklyReportCalculator.calculate(7, days, null, List.of());

        assertThat(figures.diet().periodDays()).isEqualTo(7);
        assertThat(figures.diet().loggedDays()).isEqualTo(5);
        assertThat(figures.diet().achievedDays()).isEqualTo(4);
        assertThat(figures.diet().avgIntakeKcal()).isEqualTo(1600);
        assertThat(figures.diet().avgTargetKcal()).isEqualTo(1800);
        assertThat(figures.diet().level()).isEqualTo(DietLevel.FAIR);
        assertThat(figures.hasRecords()).isTrue();
    }

    // T3 라벨 경계: 0.7 이상 GOOD, 0.4 이상 FAIR, 기록 없음 NO_RECORD
    @ParameterizedTest
    @CsvSource({
        "7,5,5,GOOD",
        "7,7,4,FAIR",
        "7,7,3,FAIR",
        "7,7,2,LOW",
        "4,4,3,GOOD",
        "7,0,0,NO_RECORD"
    })
    void 식단_라벨_기준(int period, int logged, int achieved, DietLevel expected) {
        assertThat(WeeklyReportCalculator.dietLevel(period, logged, achieved)).isEqualTo(expected);
    }

    // T3 기록한 날이 없으면 평균은 null이다
    @Test
    void 기록한_날이_없으면_평균과_영양소가_비고_기록_없음이다() {
        List<Day> days = List.of(day(MONDAY, 0, 0, "0", "0", "0", false));

        Figures figures = WeeklyReportCalculator.calculate(1, days, null, List.of());

        assertThat(figures.diet().avgIntakeKcal()).isNull();
        assertThat(figures.diet().avgTargetKcal()).isNull();
        assertThat(figures.diet().level()).isEqualTo(DietLevel.NO_RECORD);
        assertThat(figures.nutrients().proteinRate()).isNull();
        assertThat(figures.nutrients().weakest()).isNull();
        assertThat(figures.hasRecords()).isFalse();
    }

    // T4
    @Test
    void 영양소_달성률은_평균_섭취_g을_평균_목표_g으로_나눈다() {
        // 단백질 평균 섭취 97.2g, 목표 135g -> 72.0%. 탄수 180g 섭취 -> 100.0%. 지방 60g -> 100.0%
        List<Day> days =
                List.of(
                        day(MONDAY, 1, 1800, "180", "97.2", "60", true),
                        day(MONDAY.plusDays(1), 1, 1800, "180", "97.2", "60", true));

        Figures figures = WeeklyReportCalculator.calculate(7, days, null, List.of());

        assertThat(figures.nutrients().proteinRate()).isEqualByComparingTo("72.0");
        assertThat(figures.nutrients().carbRate()).isEqualByComparingTo("100.0");
        assertThat(figures.nutrients().fatRate()).isEqualByComparingTo("100.0");
        assertThat(figures.nutrients().weakest()).isEqualTo(Macro.PROTEIN);
    }

    // T4 세 값이 모두 90% 이상이면 가장 부족한 영양소가 없다
    @Test
    void 모두_90퍼센트_이상이면_가장_부족한_영양소는_없다() {
        List<Day> days = List.of(day(MONDAY, 1, 1800, "162", "121.5", "54", true));

        Figures figures = WeeklyReportCalculator.calculate(7, days, null, List.of());

        assertThat(figures.nutrients().carbRate()).isEqualByComparingTo("90.0");
        assertThat(figures.nutrients().weakest()).isNull();
    }

    // T4 가장 낮은 값이 같으면 단백질, 탄수화물, 지방 순이다
    @Test
    void 가장_낮은_값이_같으면_단백질을_먼저_고른다() {
        // 탄수 90g/180g = 50%, 단백질 67.5g/135g = 50%
        List<Day> days = List.of(day(MONDAY, 1, 1800, "90", "67.5", "60", true));

        Figures figures = WeeklyReportCalculator.calculate(7, days, null, List.of());

        assertThat(figures.nutrients().carbRate()).isEqualByComparingTo("50.0");
        assertThat(figures.nutrients().proteinRate()).isEqualByComparingTo("50.0");
        assertThat(figures.nutrients().weakest()).isEqualTo(Macro.PROTEIN);
    }

    // T5
    @Test
    void 운동은_판정을_옮기고_목표가_없으면_NO_GOAL이다() {
        Figures missed =
                WeeklyReportCalculator.calculate(
                        7, List.of(), new WorkoutResult(3, 4, false), List.of());
        Figures achieved =
                WeeklyReportCalculator.calculate(
                        7, List.of(), new WorkoutResult(4, 4, true), List.of());
        Figures noGoal = WeeklyReportCalculator.calculate(7, List.of(), null, List.of());

        assertThat(missed.workout().countedCount()).isEqualTo(3);
        assertThat(missed.workout().targetCount()).isEqualTo(4);
        assertThat(missed.workout().level()).isEqualTo(WorkoutLevel.MISSED);
        assertThat(achieved.workout().level()).isEqualTo(WorkoutLevel.ACHIEVED);
        assertThat(noGoal.workout().countedCount()).isNull();
        assertThat(noGoal.workout().targetCount()).isNull();
        assertThat(noGoal.workout().level()).isEqualTo(WorkoutLevel.NO_GOAL);
        assertThat(missed.hasRecords()).isTrue();
    }

    // T6
    @Test
    void 체중은_첫_기록과_마지막_기록의_차이다() {
        Figures three =
                WeeklyReportCalculator.calculate(
                        7,
                        List.of(),
                        null,
                        List.of(
                                weight(MONDAY.plusDays(6), "71.90"),
                                weight(MONDAY, "72.40"),
                                weight(MONDAY.plusDays(3), "72.00")));
        Figures one =
                WeeklyReportCalculator.calculate(
                        7, List.of(), null, List.of(weight(MONDAY, "72.40")));
        Figures flat =
                WeeklyReportCalculator.calculate(
                        7,
                        List.of(),
                        null,
                        List.of(weight(MONDAY, "72.40"), weight(MONDAY.plusDays(1), "72.30")));
        Figures none = WeeklyReportCalculator.calculate(7, List.of(), null, List.of());

        assertThat(three.weight().firstKg()).isEqualByComparingTo("72.40");
        assertThat(three.weight().lastKg()).isEqualByComparingTo("71.90");
        assertThat(three.weight().changeKg()).isEqualByComparingTo("-0.50");
        assertThat(three.weight().trend()).isEqualTo(WeightTrend.DOWN);
        assertThat(one.weight().firstKg()).isEqualByComparingTo("72.40");
        assertThat(one.weight().changeKg()).isNull();
        assertThat(one.weight().trend()).isEqualTo(WeightTrend.NO_RECORD);
        assertThat(flat.weight().trend()).isEqualTo(WeightTrend.FLAT);
        assertThat(none.weight().firstKg()).isNull();
        assertThat(none.weight().trend()).isEqualTo(WeightTrend.NO_RECORD);
        assertThat(one.hasRecords()).isTrue();
    }

    private static Day day(
            LocalDate date,
            int mealCount,
            int kcal,
            String carb,
            String protein,
            String fat,
            Boolean achieved) {
        return new Day(
                date,
                mealCount,
                kcal,
                new BigDecimal(carb),
                new BigDecimal(protein),
                new BigDecimal(fat),
                TARGET,
                RATIO,
                achieved);
    }

    private static WeightEntry weight(LocalDate date, String kg) {
        return new WeightEntry(date, new BigDecimal(kg));
    }
}

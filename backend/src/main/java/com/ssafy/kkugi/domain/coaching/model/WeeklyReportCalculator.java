package com.ssafy.kkugi.domain.coaching.model;

import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.Comment;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.Diet;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.DietLevel;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.Macro;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.Nutrients;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.Weight;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.WeightTrend;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.Workout;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.WorkoutLevel;
import java.math.BigDecimal;
import java.math.MathContext;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 주간 리포트의 숫자와 라벨을 계산한다(모델 문서 1.1 주간 리포트 행, S15P31E101-460 D5). 저장소를 모르는 순수 계산이다.
 *
 * <ul>
 *   <li>평균은 식사를 하나 이상 기록한 날로만 낸다.
 *   <li>영양소 목표 g은 그날 목표 칼로리에 그날 계획 버전의 비율을 곱하고 칼로리 계수(탄수화물·단백질 4, 지방 9)로 나눈 값이다.
 *   <li>가장 부족한 영양소는 달성률이 가장 낮고 90% 미만인 영양소다. 같으면 단백질, 탄수화물, 지방 순으로 고른다.
 *   <li>식단 라벨은 달성일을 기간 일수로 나눈 값이 0.7 이상이면 GOOD, 0.4 이상이면 FAIR, 그 밖은 LOW다. 기록한 날이 없으면 NO_RECORD다.
 *   <li>체중 라벨은 기록이 둘 이상일 때 차이 절댓값이 0.2kg 미만이면 FLAT이다.
 * </ul>
 */
public final class WeeklyReportCalculator {

    static final BigDecimal WEAK_RATE = new BigDecimal("90");
    static final BigDecimal FLAT_KG = new BigDecimal("0.2");
    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final BigDecimal FOUR = new BigDecimal("4");
    private static final BigDecimal NINE = new BigDecimal("9");
    private static final MathContext PRECISION = MathContext.DECIMAL64;

    /** 가장 낮은 값이 같을 때 고르는 순서. */
    private static final List<Macro> TIE_ORDER = List.of(Macro.PROTEIN, Macro.CARB, Macro.FAT);

    private WeeklyReportCalculator() {}

    /**
     * 기간의 하루 하나.
     *
     * @param mealCount 그날 식사 수. 0이면 기록하지 않은 날이다
     * @param targetKcal 그날 하루 목표의 목표 칼로리. 하루 목표가 없으면 null
     * @param ratio 그날 열린 계획 버전의 영양 비율. 없으면 null
     * @param achieved 그날 하루 목표 판정. 판정 전이거나 하루 목표가 없으면 null
     */
    public record Day(
            LocalDate date,
            int mealCount,
            int kcal,
            BigDecimal carbohydrateG,
            BigDecimal proteinG,
            BigDecimal fatG,
            BigDecimal targetKcal,
            MacroRatio ratio,
            Boolean achieved) {

        boolean logged() {
            return mealCount > 0;
        }

        boolean hasTarget() {
            return targetKcal != null && ratio != null;
        }
    }

    /** 그 주의 주간 운동 판정. 목표가 없던 주는 null로 넘긴다. */
    public record WorkoutResult(int countedCount, int targetCount, boolean achieved) {}

    /** 기간 안의 체중 기록 하나. */
    public record WeightEntry(LocalDate date, BigDecimal kg) {}

    /**
     * 코멘트를 뺀 계산 결과.
     *
     * @param hasRecords 기간 안에 식사, 체중, 인정 운동 중 하나라도 있는가. 없으면 AI를 부르지 않는다
     */
    public record Figures(
            Diet diet, Nutrients nutrients, Workout workout, Weight weight, boolean hasRecords) {

        public WeeklyReportContent withComment(Comment comment) {
            return new WeeklyReportContent(
                    WeeklyReportContent.VERSION, diet, nutrients, workout, weight, comment);
        }
    }

    public static Figures calculate(
            int periodDays, List<Day> days, WorkoutResult workout, List<WeightEntry> weights) {
        if (periodDays < 1 || periodDays > 7) {
            throw new IllegalArgumentException("기간 일수는 1~7이다");
        }
        List<Day> logged = days.stream().filter(Day::logged).toList();
        boolean hasRecords =
                !logged.isEmpty()
                        || !weights.isEmpty()
                        || (workout != null && workout.countedCount() > 0);
        return new Figures(
                diet(periodDays, days, logged),
                nutrients(logged),
                workout(workout),
                weight(weights),
                hasRecords);
    }

    static DietLevel dietLevel(int periodDays, int loggedDays, int achievedDays) {
        if (loggedDays == 0) {
            return DietLevel.NO_RECORD;
        }
        if (achievedDays * 10 >= periodDays * 7) {
            return DietLevel.GOOD;
        }
        if (achievedDays * 10 >= periodDays * 4) {
            return DietLevel.FAIR;
        }
        return DietLevel.LOW;
    }

    private static Diet diet(int periodDays, List<Day> days, List<Day> logged) {
        int achievedDays =
                (int) days.stream().filter(d -> Boolean.TRUE.equals(d.achieved())).count();
        Integer avgIntake =
                logged.isEmpty()
                        ? null
                        : average(logged.stream().map(d -> BigDecimal.valueOf(d.kcal())).toList());
        List<BigDecimal> targets =
                logged.stream().map(Day::targetKcal).filter(Objects::nonNull).toList();
        Integer avgTarget = targets.isEmpty() ? null : average(targets);
        return new Diet(
                periodDays,
                logged.size(),
                achievedDays,
                avgIntake,
                avgTarget,
                dietLevel(periodDays, logged.size(), achievedDays));
    }

    private static Integer average(List<BigDecimal> values) {
        BigDecimal sum = values.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        return sum.divide(BigDecimal.valueOf(values.size()), 0, RoundingMode.HALF_UP)
                .intValueExact();
    }

    private static Nutrients nutrients(List<Day> logged) {
        List<Day> base = logged.stream().filter(Day::hasTarget).toList();
        if (base.isEmpty()) {
            return new Nutrients(null, null, null, null);
        }
        Map<Macro, BigDecimal> rates = new EnumMap<>(Macro.class);
        for (Macro macro : Macro.values()) {
            BigDecimal intake = BigDecimal.ZERO;
            BigDecimal target = BigDecimal.ZERO;
            for (Day day : base) {
                intake = intake.add(intakeOf(day, macro));
                target = target.add(targetGramsOf(day, macro));
            }
            if (target.signum() != 0) {
                rates.put(macro, intake.multiply(HUNDRED).divide(target, 1, RoundingMode.HALF_UP));
            }
        }
        Macro weakest = null;
        for (Macro macro : TIE_ORDER) {
            BigDecimal rate = rates.get(macro);
            if (rate != null
                    && rate.compareTo(WEAK_RATE) < 0
                    && (weakest == null || rate.compareTo(rates.get(weakest)) < 0)) {
                weakest = macro;
            }
        }
        return new Nutrients(
                rates.get(Macro.CARB), rates.get(Macro.PROTEIN), rates.get(Macro.FAT), weakest);
    }

    private static BigDecimal intakeOf(Day day, Macro macro) {
        return switch (macro) {
            case CARB -> day.carbohydrateG();
            case PROTEIN -> day.proteinG();
            case FAT -> day.fatG();
        };
    }

    /** 그날 목표 g. 목표 칼로리에 비율%를 곱하고 100과 칼로리 계수로 나눈다. */
    static BigDecimal targetGramsOf(Day day, Macro macro) {
        BigDecimal percent =
                switch (macro) {
                    case CARB -> day.ratio().carbPercent();
                    case PROTEIN -> day.ratio().proteinPercent();
                    case FAT -> day.ratio().fatPercent();
                };
        BigDecimal factor = macro == Macro.FAT ? NINE : FOUR;
        return day.targetKcal().multiply(percent).divide(HUNDRED.multiply(factor), PRECISION);
    }

    private static Workout workout(WorkoutResult result) {
        if (result == null) {
            return new Workout(null, null, WorkoutLevel.NO_GOAL);
        }
        return new Workout(
                result.countedCount(),
                result.targetCount(),
                result.achieved() ? WorkoutLevel.ACHIEVED : WorkoutLevel.MISSED);
    }

    private static Weight weight(List<WeightEntry> entries) {
        if (entries.isEmpty()) {
            return new Weight(null, null, null, WeightTrend.NO_RECORD);
        }
        List<WeightEntry> sorted =
                entries.stream().sorted(Comparator.comparing(WeightEntry::date)).toList();
        BigDecimal first = sorted.getFirst().kg();
        BigDecimal last = sorted.getLast().kg();
        if (sorted.size() == 1) {
            return new Weight(first, last, null, WeightTrend.NO_RECORD);
        }
        BigDecimal change = last.subtract(first);
        WeightTrend trend;
        if (change.abs().compareTo(FLAT_KG) < 0) {
            trend = WeightTrend.FLAT;
        } else {
            trend = change.signum() < 0 ? WeightTrend.DOWN : WeightTrend.UP;
        }
        return new Weight(first, last, change, trend);
    }
}

package com.ssafy.kkugi.domain.coaching.model;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.EnumSet;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 기준 시각의 목표와 섭취를 보관하는 불변 판단 근거(REQ-COACH-08, S15P31E101-474). */
@Embeddable
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LastMealBasis {
    private static final BigDecimal LOWER = new BigDecimal("0.9");
    private static final BigDecimal UPPER = new BigDecimal("1.1");

    @Column(name = "target_kcal", nullable = false, precision = 8, scale = 2)
    private BigDecimal targetKcal;

    @Column(name = "carb_percent", nullable = false, precision = 8, scale = 2)
    private BigDecimal carbPercent;

    @Column(name = "protein_percent", nullable = false, precision = 8, scale = 2)
    private BigDecimal proteinPercent;

    @Column(name = "fat_percent", nullable = false, precision = 8, scale = 2)
    private BigDecimal fatPercent;

    @Column(name = "intake_kcal", nullable = false)
    private int intakeKcal;

    @Column(name = "intake_carb_g", nullable = false, precision = 8, scale = 2)
    private BigDecimal intakeCarbG;

    @Column(name = "intake_protein_g", nullable = false, precision = 8, scale = 2)
    private BigDecimal intakeProteinG;

    @Column(name = "intake_fat_g", nullable = false, precision = 8, scale = 2)
    private BigDecimal intakeFatG;

    /** 목표와 기준 시각의 섭취로 근거를 만든다(REQ-COACH-08, S15P31E101-474). */
    public LastMealBasis(
            BigDecimal targetKcal,
            MacroRatio macroRatio,
            int intakeKcal,
            BigDecimal intakeCarbG,
            BigDecimal intakeProteinG,
            BigDecimal intakeFatG) {
        if (targetKcal == null
                || targetKcal.signum() <= 0
                || macroRatio == null
                || intakeKcal < 0
                || negative(intakeCarbG)
                || negative(intakeProteinG)
                || negative(intakeFatG)
                || negative(macroRatio.carbPercent())
                || negative(macroRatio.proteinPercent())
                || negative(macroRatio.fatPercent())) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }
        this.targetKcal = targetKcal;
        this.carbPercent = macroRatio.carbPercent();
        this.proteinPercent = macroRatio.proteinPercent();
        this.fatPercent = macroRatio.fatPercent();
        this.intakeKcal = intakeKcal;
        this.intakeCarbG = intakeCarbG;
        this.intakeProteinG = intakeProteinG;
        this.intakeFatG = intakeFatG;
    }

    private static boolean negative(BigDecimal value) {
        return value == null || value.signum() < 0;
    }

    /** 보관한 영양 비율을 돌려준다(REQ-COACH-08, S15P31E101-474). */
    public MacroRatio getMacroRatio() {
        return new MacroRatio(carbPercent, proteinPercent, fatPercent);
    }

    /** 섭취가 목표의 90% 이상인지 판단한다(REQ-COACH-08, S15P31E101-474). */
    public boolean isGoalMet() {
        return isGoalMet(targetKcal, intakeKcal);
    }

    /** 근거를 만들기 전에 목표와 섭취 열량만으로 같은 판단을 한다. */
    public static boolean isGoalMet(BigDecimal targetKcal, int intakeKcal) {
        return BigDecimal.valueOf(intakeKcal).compareTo(targetKcal.multiply(LOWER)) >= 0;
    }

    /** 영양소별 목표 g을 소수 첫째 자리로 반올림한다(REQ-COACH-08, S15P31E101-474). */
    public Map<LastMealMacro, BigDecimal> macroTargets() {
        return Map.of(
                LastMealMacro.CARBOHYDRATE,
                target(carbPercent, 4),
                LastMealMacro.PROTEIN,
                target(proteinPercent, 4),
                LastMealMacro.FAT,
                target(fatPercent, 9));
    }

    private BigDecimal target(BigDecimal percent, int kcalPerGram) {
        return targetKcal
                .multiply(percent)
                .divide(BigDecimal.valueOf(100L * kcalPerGram), 1, RoundingMode.HALF_UP);
    }

    /** 목표의 90% 미만으로 섭취한 영양소를 돌려준다(REQ-COACH-08, S15P31E101-474). */
    public Set<LastMealMacro> deficientMacros() {
        Map<LastMealMacro, BigDecimal> targets = macroTargets();
        Map<LastMealMacro, BigDecimal> intakes =
                Map.of(
                        LastMealMacro.CARBOHYDRATE,
                        intakeCarbG,
                        LastMealMacro.PROTEIN,
                        intakeProteinG,
                        LastMealMacro.FAT,
                        intakeFatG);
        Set<LastMealMacro> result = EnumSet.noneOf(LastMealMacro.class);
        targets.forEach(
                (macro, target) -> {
                    if (intakes.get(macro).compareTo(target.multiply(LOWER)) < 0) result.add(macro);
                });
        return Set.copyOf(result);
    }

    /**
     * 후보를 고를 영양소다. 부족한 영양소가 있으면 그 집합이고, 없으면 목표 대비 섭취 비율이 가장 낮은 영양소 하나다. 영양소 목표는 목표 칼로리에서 나오므로 열량만
     * 모자란 날은 음식 데이터 오차로만 드물게 생긴다 (REQ-COACH-08, S15P31E101-474, 2026-11-03 사용자 결정).
     */
    public Set<LastMealMacro> recommendationFocus() {
        Set<LastMealMacro> deficient = deficientMacros();
        if (!deficient.isEmpty()) return deficient;
        Map<LastMealMacro, BigDecimal> intakes =
                Map.of(
                        LastMealMacro.CARBOHYDRATE,
                        intakeCarbG,
                        LastMealMacro.PROTEIN,
                        intakeProteinG,
                        LastMealMacro.FAT,
                        intakeFatG);
        Map<LastMealMacro, BigDecimal> targets = macroTargets();
        LastMealMacro lowest = null;
        BigDecimal lowestRate = null;
        for (LastMealMacro macro : LastMealMacro.values()) {
            BigDecimal target = targets.get(macro);
            if (target.signum() <= 0) continue;
            BigDecimal rate = intakes.get(macro).divide(target, 6, RoundingMode.HALF_UP);
            if (lowestRate == null || rate.compareTo(lowestRate) < 0) {
                lowest = macro;
                lowestRate = rate;
            }
        }
        return lowest == null ? Set.of() : Set.of(lowest);
    }

    /** 하루 열량을 목표의 90~110%로 채울 범위를 계산한다(REQ-COACH-08, S15P31E101-474). */
    public KcalRange recommendableKcalRange() {
        BigDecimal intake = BigDecimal.valueOf(intakeKcal);
        return new KcalRange(
                targetKcal.multiply(LOWER).subtract(intake).max(BigDecimal.ZERO),
                targetKcal.multiply(UPPER).subtract(intake));
    }

    /** 열량 경계에 맞춘 정수 g을 돌려준다. 맞는 양이 없으면 빈 값이다(REQ-COACH-08, S15P31E101-474). */
    public OptionalInt adjustGrams(BigDecimal kcalPer100g, int proposedGrams) {
        if (kcalPer100g == null || kcalPer100g.signum() <= 0) return OptionalInt.empty();
        KcalRange range = recommendableKcalRange();
        BigDecimal grams = BigDecimal.valueOf(proposedGrams);
        BigDecimal kcal = kcalPer100g.multiply(grams).movePointLeft(2);
        if (kcal.compareTo(range.lower()) < 0) {
            grams = range.lower().movePointRight(2).divide(kcalPer100g, 0, RoundingMode.CEILING);
        } else if (kcal.compareTo(range.upper()) > 0) {
            grams = range.upper().movePointRight(2).divide(kcalPer100g, 0, RoundingMode.FLOOR);
        }
        if (grams.compareTo(BigDecimal.ONE) < 0
                || grams.compareTo(BigDecimal.valueOf(2000)) > 0
                || !range.contains(kcalPer100g.multiply(grams).movePointLeft(2)))
            return OptionalInt.empty();
        return OptionalInt.of(grams.intValueExact());
    }

    /** 추천 열량의 양 끝을 포함하는 범위(REQ-COACH-08, S15P31E101-474). */
    public record KcalRange(BigDecimal lower, BigDecimal upper) {
        /** 열량이 양 끝을 포함한 범위 안인지 확인한다(REQ-COACH-08, S15P31E101-474). */
        public boolean contains(BigDecimal kcal) {
            return kcal != null && kcal.compareTo(lower) >= 0 && kcal.compareTo(upper) <= 0;
        }
    }
}

package com.ssafy.kkugi.domain.coaching.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.Map;
import lombok.*;

/** 배치와 다시 추천 장에 조합 표시 값을 함께 보관한다(S15P31E101-583). */
@Embeddable
@Getter
@NoArgsConstructor
public class LastMealDetails {
    @Column(name = "light_dinner", nullable = false)
    private boolean lightDinner;

    @Column(name = "insufficient", nullable = false)
    private boolean insufficient;

    @Column(name = "short_carb_g", precision = 8, scale = 2)
    private BigDecimal shortCarbG;

    @Column(name = "short_protein_g", precision = 8, scale = 2)
    private BigDecimal shortProteinG;

    @Column(name = "short_fat_g", precision = 8, scale = 2)
    private BigDecimal shortFatG;

    public LastMealDetails(LastMealCombo combo) {
        lightDinner = combo.lightDinner();
        insufficient = combo.insufficient();
        shortCarbG = combo.shortfalls().get(LastMealMacro.CARBOHYDRATE);
        shortProteinG = combo.shortfalls().get(LastMealMacro.PROTEIN);
        shortFatG = combo.shortfalls().get(LastMealMacro.FAT);
    }

    public Map<LastMealMacro, BigDecimal> shortfalls() {
        var result = new EnumMap<LastMealMacro, BigDecimal>(LastMealMacro.class);
        if (shortCarbG != null) result.put(LastMealMacro.CARBOHYDRATE, shortCarbG);
        if (shortProteinG != null) result.put(LastMealMacro.PROTEIN, shortProteinG);
        if (shortFatG != null) result.put(LastMealMacro.FAT, shortFatG);
        return Map.copyOf(result);
    }
}

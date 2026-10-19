package com.ssafy.kkugi.domain.coaching.model;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;

/** 영양 비율. 탄수화물·단백질·지방이 목표 칼로리에서 차지하는 퍼센트이고 셋의 합은 100이다(모델 문서 1.2). 셋이 항상 함께 다닌다. */
public record MacroRatio(BigDecimal carbPercent, BigDecimal proteinPercent, BigDecimal fatPercent) {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    public MacroRatio {
        if (carbPercent == null || proteinPercent == null || fatPercent == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }
        if (carbPercent.add(proteinPercent).add(fatPercent).compareTo(HUNDRED) != 0) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }
    }

    /** 단백질과 지방 퍼센트를 반올림해 정하고 탄수화물은 나머지로 둔다. 셋을 각각 반올림하면 합이 99.9나 100.1이 될 수 있어서다. */
    static MacroRatio fromProteinAndFat(BigDecimal proteinPercent, BigDecimal fatPercent) {
        return new MacroRatio(
                HUNDRED.subtract(proteinPercent).subtract(fatPercent), proteinPercent, fatPercent);
    }
}

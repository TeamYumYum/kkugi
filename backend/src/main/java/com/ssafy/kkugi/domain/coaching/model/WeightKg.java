package com.ssafy.kkugi.domain.coaching.model;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.math.BigDecimal;
import java.math.RoundingMode;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 체중(kg). 입력값 그대로 20 이상 300 이하인지 확인한 뒤 소수 둘째 자리로 반올림해 보관한다(Q-COACH-15, 모델 문서 1.2). 범위를 반올림 전에 비교하므로
 * 19.995는 거절된다. 만든 뒤 바뀌지 않는다.
 */
@Embeddable
@Getter
@EqualsAndHashCode
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WeightKg {

    static final BigDecimal MIN = new BigDecimal("20");
    static final BigDecimal MAX = new BigDecimal("300");

    @Column(name = "weight_kg", nullable = false, precision = 8, scale = 2)
    private BigDecimal value;

    private WeightKg(BigDecimal value) {
        this.value = value;
    }

    /**
     * 범위를 벗어나면 {@link ErrorCode#WEIGHT_OUT_OF_RANGE}. 범위는 입력값으로 먼저 비교한다. 반올림을 먼저 하면 19.995가 20.00으로
     * 통과하고, 지수가 큰 입력(예: 1E+100000000)에서 반올림 계산이 오래 걸린다.
     */
    public static WeightKg of(BigDecimal value) {
        if (value == null || value.compareTo(MIN) < 0 || value.compareTo(MAX) > 0) {
            throw new BusinessException(ErrorCode.WEIGHT_OUT_OF_RANGE);
        }
        return new WeightKg(value.setScale(2, RoundingMode.HALF_UP));
    }
}

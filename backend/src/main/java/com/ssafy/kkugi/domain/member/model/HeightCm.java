package com.ssafy.kkugi.domain.member.model;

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
 * 키(cm). 입력값 그대로 100 이상 250 이하인지 확인한 뒤 소수 둘째 자리로 반올림해 보관한다(Q-MEMBER-04·12, 모델 문서 1.2). 범위를 반올림 전에
 * 비교하므로 99.995는 거절된다. 만든 뒤 바뀌지 않는다.
 */
@Embeddable
@Getter
@EqualsAndHashCode
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class HeightCm {

    static final BigDecimal MIN = new BigDecimal("100");
    static final BigDecimal MAX = new BigDecimal("250");

    @Column(name = "height_cm", nullable = false, precision = 8, scale = 2)
    private BigDecimal value;

    private HeightCm(BigDecimal value) {
        this.value = value;
    }

    /** 범위를 벗어나거나 값이 없으면 {@link ErrorCode#MEMBER_HEIGHT_OUT_OF_RANGE}. */
    public static HeightCm of(BigDecimal value) {
        if (value == null || value.compareTo(MIN) < 0 || value.compareTo(MAX) > 0) {
            throw new BusinessException(ErrorCode.MEMBER_HEIGHT_OUT_OF_RANGE);
        }
        return new HeightCm(value.setScale(2, RoundingMode.HALF_UP));
    }
}

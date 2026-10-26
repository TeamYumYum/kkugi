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
 * 프로필의 몸무게(kg). 온보딩 때 입력한 시작 체중이고 프로필 수정으로 바뀌지 않는다. 현재 몸무게는 Coaching 체중 기록이 갖는다 (S15P31E101-237).
 * 입력값 그대로 20 이상 300 이하인지 확인한 뒤 소수 둘째 자리로 반올림해 보관한다(Q-MEMBER-04·12, 모델 문서 1.2). Coaching 체중 기록과 같은
 * 규칙이지만 다른 컨텍스트라 그 값 객체를 쓰지 않는다(ADR-0021).
 */
@Embeddable
@Getter
@EqualsAndHashCode
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MemberWeightKg {

    static final BigDecimal MIN = new BigDecimal("20");
    static final BigDecimal MAX = new BigDecimal("300");

    @Column(name = "weight_kg", nullable = false, precision = 8, scale = 2)
    private BigDecimal value;

    private MemberWeightKg(BigDecimal value) {
        this.value = value;
    }

    /** 범위를 벗어나거나 값이 없으면 {@link ErrorCode#MEMBER_WEIGHT_OUT_OF_RANGE}. */
    public static MemberWeightKg of(BigDecimal value) {
        if (value == null || value.compareTo(MIN) < 0 || value.compareTo(MAX) > 0) {
            throw new BusinessException(ErrorCode.MEMBER_WEIGHT_OUT_OF_RANGE);
        }
        return new MemberWeightKg(value.setScale(2, RoundingMode.HALF_UP));
    }
}

package com.ssafy.kkugi.domain.coaching.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;

/**
 * 추정 상태(모델 문서 1.2, REQ-COACH-14). 회원의 실제 하루 소모 칼로리 추정과 그 불확실성(분산)이 함께 다닌다. 계획 버전마다 시점 값으로 {@code
 * program.estimate}에 보관한다. 계산은 docs/design/weekly-target-adjustment.md 2장을 따른다.
 *
 * @param tdeeKcal 추정 소모 칼로리(kcal/일). 평균 운동 소모를 포함한다
 * @param variance 추정의 분산(kcal²)
 */
// 저장된 estimate에 모르는 속성이 있어도 버전을 읽을 수 있게 한다(코드를 되돌릴 때)
@JsonIgnoreProperties(ignoreUnknown = true)
public record EstimateState(double tdeeKcal, double variance) {

    /** 첫 추정의 불확실성. 표준편차 300kcal(구현 기준 3장). */
    public static final double INITIAL_VARIANCE = 300.0 * 300.0;

    public EstimateState {
        // NaN도 거절한다. NaN > 0은 거짓이다
        if (!(tdeeKcal > 0) || !(variance > 0)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }
    }
}

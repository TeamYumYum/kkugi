package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.AdjustmentBasis;
import com.ssafy.kkugi.domain.coaching.model.EstimateState;
import java.math.BigDecimal;

/**
 * 계산 한 번의 결과(구현 기준 4.2). 세 갈래뿐이라 {@code switch}가 빠진 갈래를 컴파일 때 잡는다. 기록 부족은 오류가 아니라 정상 결과이므로 예외가 아니라
 * {@link Held}다.
 */
public sealed interface AdjustOutcome {

    /** 새 목표를 계산했다. */
    record Adjusted(BigDecimal targetKcal, EstimateState estimate, AdjustmentBasis basis)
            implements AdjustOutcome {}

    /** 기록 부족이나 기록 이상으로 목표를 그대로 둔다. 근거에 사유가 있다. */
    record Held(EstimateState estimate, AdjustmentBasis basis) implements AdjustOutcome {}

    /** 계산 서버가 응답하지 않았거나 오류를 냈다. 사유는 로그용 코드이고 오류 본문은 담지 않는다. */
    record Failed(String reason) implements AdjustOutcome {}
}

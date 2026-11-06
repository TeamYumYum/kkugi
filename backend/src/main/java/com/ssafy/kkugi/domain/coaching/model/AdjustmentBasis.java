package com.ssafy.kkugi.domain.coaching.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.math.BigDecimal;

/**
 * 조정 근거(모델 문서 1.2, REQ-COACH-14, Q-COACH-09). 계획 버전마다 시점 값으로 {@code program.basis}에 보관하고 폰에 그대로 보여
 * 준다. 필드 이름은 FastAPI {@code POST /ai/plan/weekly-adjust} 응답의 {@code basis}와 같다(S15P31E101-496). 첫
 * 목표는 추천값과 BMI 확인 여부만 채운다.
 *
 * @param avgIntakeKcal 기록한 날의 평균 섭취. 첫 목표는 null
 * @param loggedDays 식사를 기록한 날 수. 첫 목표는 null
 * @param weighIns 체중 기록 수. 첫 목표는 null
 * @param weightKgPerWeek 체중 기록의 기울기(kg/주). 첫 목표나 계산하지 못한 경우 null
 * @param estimatedTdeeKcal 그 버전의 추정 소모 칼로리
 * @param recommendedKcal 그 계산의 추천 목표. 직접 수정 범위(±20%)의 기준
 * @param holdReason 유지한 이유. 조정했거나 첫 목표면 null
 * @param goalCheckNeeded BMI 경계 때문에 유지 속도로 계산했다. 폰이 건강 목표 변경을 묻는다
 * @param anchorTargetKcal 다시 계산으로 연 버전의 출발 목표. 계산 서버 응답에는 없고 서버만 쓴다. 다시 계산을 여러 번 눌러도 주당 변화폭이 이 값에서
 *     재어지게 한다(S15P31E101-499 리뷰). 주간 재조정이 만든 근거는 null이다
 */
// 저장된 basis에 모르는 속성이 있어도 버전을 읽을 수 있게 한다(계약에 필드가 더해질 때)
@JsonIgnoreProperties(ignoreUnknown = true)
public record AdjustmentBasis(
        Integer avgIntakeKcal,
        Integer loggedDays,
        Integer weighIns,
        Double weightKgPerWeek,
        double estimatedTdeeKcal,
        BigDecimal recommendedKcal,
        String holdReason,
        boolean goalCheckNeeded,
        BigDecimal anchorTargetKcal) {

    /** 첫 목표의 근거. 기록이 없으므로 추천값과 BMI 확인 여부만 있다. */
    public static AdjustmentBasis initial(
            double estimatedTdeeKcal, BigDecimal recommendedKcal, boolean goalCheckNeeded) {
        return new AdjustmentBasis(
                null,
                null,
                null,
                null,
                estimatedTdeeKcal,
                recommendedKcal,
                null,
                goalCheckNeeded,
                null);
    }

    /** 다시 계산 버전의 출발 목표를 단 근거. */
    public AdjustmentBasis withAnchor(BigDecimal anchorTargetKcal) {
        return new AdjustmentBasis(
                avgIntakeKcal,
                loggedDays,
                weighIns,
                weightKgPerWeek,
                estimatedTdeeKcal,
                recommendedKcal,
                holdReason,
                goalCheckNeeded,
                anchorTargetKcal);
    }
}

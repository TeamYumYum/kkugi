package com.ssafy.kkugi.domain.coaching.application;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.ssafy.kkugi.domain.coaching.model.EstimateState;
import com.ssafy.kkugi.domain.coaching.model.Gender;
import com.ssafy.kkugi.domain.coaching.model.HealthGoal;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * 주간 목표 조정 계산을 받는 포트(S15P31E101-498 D1, ADR-0021). 구현은 {@code infrastructure/ai}가 FastAPI {@code
 * POST /ai/plan/weekly-adjust}(S15P31E101-496)로 한다. 실패는 예외가 아니라 {@link AdjustOutcome.Failed}로 돌려준다.
 */
public interface PlanAdjuster {

    AdjustOutcome adjust(Request request);

    /** FastAPI 요청 본문. 필드 이름이 그대로 JSON 이름이 된다(계약 {@code ai/app/schemas/plan.py}). */
    record Request(
            EstimateState estimate,
            BigDecimal previousTargetKcal,
            Profile profile,
            List<Intake> intakes,
            List<Weight> weights) {}

    record Profile(
            Gender gender, BigDecimal heightCm, BigDecimal weightKg, HealthGoal healthGoal) {}

    /** 하루 섭취. 식사가 없는 날은 {@code mealCount} 0이다. 0kcal을 먹은 날과 구분하기 위해서다. */
    record Intake(
            @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd") LocalDate date,
            int kcal,
            int mealCount) {}

    record Weight(
            @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd") LocalDate date,
            BigDecimal kg) {}
}

package com.ssafy.kkugi.domain.coaching.model;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.Period;

/** 코칭 계획 계산 입력(모델 문서 1.2 계획 계산 입력). Member 프로필에서 읽어 그 시점 값으로 보관한다. 모든 값이 필수이고 키·몸무게는 0보다 크다. */
// 저장된 calc_input에 모르는 속성이 있어도(MVP2 AI 계획 입력 추가 등) 계획을 읽을 수 있게 한다
@JsonIgnoreProperties(ignoreUnknown = true)
public record PlanInput(
        Gender gender,
        // 계획의 calc_input JSON에 배열이 아니라 "1996-03-01"로 남긴다. 다른 쪽(ai 읽기 등)이 읽기 쉽다
        @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd") LocalDate birthDate,
        BigDecimal heightCm,
        BigDecimal weightKg,
        HealthGoal healthGoal,
        ActivityLevel activityLevel) {

    public PlanInput {
        if (gender == null
                || birthDate == null
                || healthGoal == null
                || activityLevel == null
                || !isPositive(heightCm)
                || !isPositive(weightKg)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }
    }

    /**
     * {@code date}에 만 나이. 날짜는 호출자가 한국 시간 기준으로 넘긴다(REQ-NF-06). 생년월일이 {@code date}보다 뒤면 {@link
     * ErrorCode#INVALID_INPUT}. 내일 태어난 사람도 0세로 계산되므로 나이가 아니라 날짜로 비교한다.
     */
    public int ageOn(LocalDate date) {
        if (birthDate.isAfter(date)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT);
        }
        return Period.between(birthDate, date).getYears();
    }

    private static boolean isPositive(BigDecimal value) {
        return value != null && value.signum() > 0;
    }
}

package com.ssafy.kkugi.domain.meal.application;

import java.time.LocalDateTime;

/**
 * 여러 회원의 하루 섭취를 한 번에 읽을 때 쓰는 회원별 요약. Meal 모델 타입을 내보내지 않으려고 값만 담는다.
 *
 * @param memberId 회원 ID
 * @param kcal 그날 칼로리 합계. {@link DailyNutritionView#kcal()}와 같은 값이다
 * @param lastEatenAt 그날 지우지 않은 식사 중 가장 늦은 식사 시각(한국 시간)
 */
public record MemberDailyIntakeView(long memberId, int kcal, LocalDateTime lastEatenAt) {}

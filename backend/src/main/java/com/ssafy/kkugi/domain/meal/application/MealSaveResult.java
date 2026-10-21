package com.ssafy.kkugi.domain.meal.application;

/**
 * 식사 저장의 결과.
 *
 * @param meal 저장 뒤 식사의 현재 값. 낮은 순번이라 적용하지 않았으면 이미 있던 값이다
 * @param created 이 요청으로 새로 만들었으면 true
 */
public record MealSaveResult(MealView meal, boolean created) {}

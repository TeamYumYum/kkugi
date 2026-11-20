package com.ssafy.kkugi.domain.meal.application;

import java.time.LocalDateTime;

/**
 * 식사 저장의 결과.
 *
 * @param meal 저장 뒤 식사의 현재 값. 낮은 순번이라 적용하지 않았으면 이미 있던 값이다
 * @param created 이 요청으로 새로 만들었으면 true
 * @param createdAt 식사를 처음 저장한 시각(한국 시간). 재전송이면 처음 저장한 시각이다. 저장 응답이 "이 기록으로 받은 첫 기록 뱃지"를 고르는 기준이다
 */
public record MealSaveResult(MealView meal, boolean created, LocalDateTime createdAt) {}

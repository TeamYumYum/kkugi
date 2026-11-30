package com.ssafy.kkugi.domain.meal.application;

/** 클라이언트가 보낸 식사 수정·삭제 멱등 키와, 이번 요청 본문의 지문. */
public record MealIdempotencyRequest(String key, String fingerprint) {}

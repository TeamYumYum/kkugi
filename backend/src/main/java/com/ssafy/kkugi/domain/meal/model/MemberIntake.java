package com.ssafy.kkugi.domain.meal.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** 회원 한 명의 기간 섭취를 DB에서 집계한 행. 칼로리는 항목마다 정수로 반올림한 값의 합이다(Q-MEAL-19). */
public record MemberIntake(Long memberId, BigDecimal kcal, LocalDateTime lastEatenAt) {}

package com.ssafy.kkugi.domain.coaching.application;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 회원의 현재 몸무게(S15P31E101-230). 가장 최근 날짜의 체중 기록이고, 기록이 하나도 없으면 온보딩 때 입력한 시작 체중이다.
 *
 * @param weightKg 체중(kg)
 * @param recordedOn 기록 날짜. 시작 체중으로 대신했으면 null
 */
public record LatestWeight(BigDecimal weightKg, LocalDate recordedOn) {}

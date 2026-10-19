package com.ssafy.kkugi.domain.growth.model;

import java.time.LocalDate;

/**
 * 판정 이력 한 칸. 하루 판정이면 그 날짜, 주간 판정이면 주 시작일과 달성 여부다. 성장 기록이 판정 기록을 객체로 들지 않고 이 값만 넘겨받아 스트릭을 센다(모델 문서
 * 2.2).
 */
public record StreakEntry(LocalDate on, boolean achieved) {}

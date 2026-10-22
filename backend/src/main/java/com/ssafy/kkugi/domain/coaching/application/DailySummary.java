package com.ssafy.kkugi.domain.coaching.application;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;

/**
 * 그날 칼로리 요약(REQ-COACH-04). 저장하지 않고 조회할 때마다 계산한다(모델 문서 1.1).
 *
 * @param goalReady 그날 하루 목표가 있는가. 없으면 목표와 남은 칼로리는 null이다(REQ-HOME-03)
 * @param remainingKcal 목표 − 섭취. 더 먹으면 음수다. 운동 소모는 MVP2에서 더한다
 * @param asOf 서버가 읽기 시작한 한국 시각(REQ-HOME-06)
 */
public record DailySummary(
        LocalDate date,
        boolean goalReady,
        BigDecimal targetKcal,
        int intakeKcal,
        BigDecimal remainingKcal,
        OffsetDateTime asOf) {}

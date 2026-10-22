package com.ssafy.kkugi.domain.coaching.event;

import java.time.LocalDate;

/**
 * 하루 목표를 판정했다(REQ-COACH-11, ADR-0008, ADR-0015). 달성하지 못한 날도 발행한다(컨텍스트 맵 Coaching → Growth). 판정
 * 트랜잭션이 커밋된 뒤에만 구독자에게 전달되고, 같은 날짜는 한 번만 발행한다. Growth는 이 결과로 식단 스트릭을 센다.
 *
 * @param goalDate 판정한 하루 목표의 날짜(한국 시간)
 */
public record DailyGoalJudged(Long memberId, LocalDate goalDate, boolean achieved) {}

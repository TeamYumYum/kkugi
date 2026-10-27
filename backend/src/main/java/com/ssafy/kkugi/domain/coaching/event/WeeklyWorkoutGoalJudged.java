package com.ssafy.kkugi.domain.coaching.event;

import java.time.LocalDate;

/**
 * 주간 운동 목표를 판정했다(REQ-COACH-16, ADR-0008, ADR-0015, S15P31E101-259). 진행 중인 주는 달성했을 때 바로 발행하고, 미달성은 주
 * 마감 때 발행한다. 판정 트랜잭션이 커밋된 뒤에만 구독자에게 전달되고, 같은 회원·주는 한 번만 발행한다. Growth는 이 결과로 운동 스트릭을 센다.
 *
 * @param weekStartDate 판정한 주의 월요일(한국 시간)
 */
public record WeeklyWorkoutGoalJudged(Long memberId, LocalDate weekStartDate, boolean achieved) {}

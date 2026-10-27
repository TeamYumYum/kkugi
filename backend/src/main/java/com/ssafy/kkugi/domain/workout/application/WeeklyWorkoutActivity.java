package com.ssafy.kkugi.domain.workout.application;

import java.time.LocalDateTime;

/**
 * 주간 운동 판정용 운동 기록 한 건(S15P31E101-259 D1). 다른 컨텍스트(Coaching)가 읽는 읽기 전용 값이다(ADR-0021).
 *
 * @param endedAt 운동 종료 시각(한국 시간)
 * @param firstSavedAt 서버에 처음 저장한 시각(한국 시간). 재전송으로 바뀌지 않는다
 * @param totalSets 실제 수행 구성의 세트 수(상태 무관). 세트 없이 건너뛴 종목은 대응하는 시작 종목의 세트 수를 더한다
 * @param completedSets 실제 수행 구성에서 완료한 세트 수
 */
public record WeeklyWorkoutActivity(
        Long sessionId,
        LocalDateTime endedAt,
        LocalDateTime firstSavedAt,
        int totalSets,
        int completedSets) {}

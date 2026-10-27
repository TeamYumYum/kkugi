package com.ssafy.kkugi.domain.workout.event;

import java.time.LocalDateTime;

/**
 * 종료한 운동 기록을 서버에 처음 저장했다(ADR-0008, REQ-WORKOUT-25). 같은 UUID 재전송·내용 충돌·삭제된 기록에는 발행하지 않는다. 저장 트랜잭션이
 * 커밋된 뒤에만 구독자에게 전달된다. Coaching이 받아 그 운동이 끝난 주의 주간 운동 목표를 판정한다(S15P31E101-259).
 *
 * @param endedAt 운동 종료 시각(한국 시간). 판정할 주를 정한다
 */
public record WorkoutSessionCompleted(Long memberId, Long sessionId, LocalDateTime endedAt) {}

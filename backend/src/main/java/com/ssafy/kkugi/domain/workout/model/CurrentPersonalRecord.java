package com.ssafy.kkugi.domain.workout.model;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 한 종목의 반복 횟수 하나에 대한 현재 PR이다(REQ-WORKOUT-31, Q-WORKOUT-18).
 *
 * <p>같은 종목의 같은 반복 횟수에서 가장 무거운 기록 하나가 그 횟수의 현재 PR이다. 유일 제약이 {@code (member_id, exercise_id, reps,
 * weight_kg)}라 같은 조합의 더 가벼운 행도 남아 있으므로, 횟수마다 최대 무게 한 줄만 고른다.
 *
 * <p>{@code kind}는 그 기록이 이전 최고를 넘어 세운 것인지({@code RECORD}) 그 조합을 처음 들어 기준선으로 보관한 것인지({@code
 * BASELINE}) 알려 준다. 둘 다 그 횟수의 현재 최고 무게라 함께 돌려주되, 뱃지가 세는 누적 PR 횟수는 {@code RECORD}만 센다(Q-GROWTH-07).
 *
 * <p>{@code sessionId}는 그 기록을 세운 운동 세션 ID다(S15P31E101-643).
 */
public record CurrentPersonalRecord(
        int reps,
        BigDecimal weightKg,
        PersonalRecord.Kind kind,
        LocalDateTime achievedAt,
        long sessionId) {}

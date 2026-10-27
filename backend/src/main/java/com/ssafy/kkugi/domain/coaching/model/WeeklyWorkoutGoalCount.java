package com.ssafy.kkugi.domain.coaching.model;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 주간 운동 목표 횟수. 정수 1 이상 7 이하다(REQ-COACH-16, 정책 1장 1, W01). 만든 뒤 바뀌지 않는다. 소수와 빈 값은 요청을 읽는 단계에서 먼저
 * 거절되고, 이 객체는 범위만 확인한다(ADR-0016).
 */
@Embeddable
@Getter
@EqualsAndHashCode
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WeeklyWorkoutGoalCount {

    static final int MIN = 1;
    static final int MAX = 7;

    /** 처음 목표를 정한 주의 목표. 그 주는 인정 운동 1회로 달성한다(정책 1장 3). */
    public static final WeeklyWorkoutGoalCount FIRST_WEEK = new WeeklyWorkoutGoalCount(MIN);

    @Column(name = "target_count", nullable = false)
    private int value;

    private WeeklyWorkoutGoalCount(int value) {
        this.value = value;
    }

    /** 범위를 벗어나거나 값이 없으면 {@link ErrorCode#WEEKLY_WORKOUT_GOAL_OUT_OF_RANGE}. */
    public static WeeklyWorkoutGoalCount of(Integer value) {
        if (value == null || value < MIN || value > MAX) {
            throw new BusinessException(ErrorCode.WEEKLY_WORKOUT_GOAL_OUT_OF_RANGE);
        }
        return new WeeklyWorkoutGoalCount(value);
    }
}

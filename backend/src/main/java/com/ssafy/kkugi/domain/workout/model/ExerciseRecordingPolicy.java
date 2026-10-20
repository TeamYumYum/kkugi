package com.ssafy.kkugi.domain.workout.model;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 항상 함께 유효해야 하는 기록 방식과 중량 의미. 공개 변경 경로 없이 값 전체로 다룬다. */
@Embeddable
@Getter
@EqualsAndHashCode
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ExerciseRecordingPolicy {
    // 기존 비활성 종목의 미이관 상태를 보존하므로 DB 컬럼은 nullable이다.
    @Enumerated(EnumType.STRING)
    @Column(name = "record_type", length = 30)
    private ExerciseRecordType recordType;

    @Enumerated(EnumType.STRING)
    @Column(name = "weight_type", length = 30)
    private ExerciseWeightType weightType;

    public ExerciseRecordingPolicy(ExerciseRecordType recordType, ExerciseWeightType weightType) {
        if (recordType == null
                || weightType == null
                || (recordType == ExerciseRecordType.WEIGHT_REPS)
                        == (weightType == ExerciseWeightType.NONE)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "기록 방식과 중량 의미의 조합이 올바르지 않다");
        }
        this.recordType = recordType;
        this.weightType = weightType;
    }
}

package com.ssafy.kkugi.domain.workout.application;

import com.ssafy.kkugi.domain.workout.model.CurrentPersonalRecord;
import java.util.List;

/**
 * 종목 하나의 현재 PR 묶음이다(REQ-WORKOUT-31, S15P31E101-563).
 *
 * @param exerciseId 조회한 종목 ID
 * @param exerciseName 운동 카탈로그의 한국어 이름. 카탈로그에 없는 종목이면 null이다
 * @param records 반복 횟수 오름차순의 현재 PR. 기록이 없으면 빈 목록이다
 */
public record ExercisePersonalRecords(
        long exerciseId, String exerciseName, List<CurrentPersonalRecord> records) {

    public ExercisePersonalRecords {
        records = List.copyOf(records);
    }
}

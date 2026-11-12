package com.ssafy.kkugi.domain.workout.application;

import com.ssafy.kkugi.domain.workout.model.WorkoutRecordSummary;
import java.math.BigDecimal;
import java.util.List;

/**
 * 기록 목록 화면의 항목 하나다(REQ-WORKOUT-28, S15P31E101-643). 요약에 수행 종목 수와 그 기록이 세운 새 PR 종목을 더한다.
 *
 * @param summary 세션과 기록 머리 열
 * @param exerciseCount 종료 당시 구성에서 완료 세트가 하나 이상인 서로 다른 종목 수
 * @param newRecordExercises 그 기록이 세운 PR을 종목마다 한 줄로 묶은 것. 수행 순번 순서다. 없으면 빈 목록이다
 */
public record WorkoutRecordListItem(
        WorkoutRecordSummary summary,
        int exerciseCount,
        List<NewRecordExercise> newRecordExercises) {

    public WorkoutRecordListItem {
        newRecordExercises = List.copyOf(newRecordExercises);
    }

    /**
     * 한 종목에서 세운 PR 가운데 가장 무거운 것(같으면 횟수가 많은 것)이다. 기준선(BASELINE)은 PR이 아니라 넣지 않는다(Q-GROWTH-07).
     *
     * @param exerciseName 수행 당시 종목 이름 사본
     */
    public record NewRecordExercise(
            long exerciseId, String exerciseName, int reps, BigDecimal weightKg) {}
}

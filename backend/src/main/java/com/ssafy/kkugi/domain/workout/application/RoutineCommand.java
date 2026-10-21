package com.ssafy.kkugi.domain.workout.application;

import com.ssafy.kkugi.domain.workout.model.Routine;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** 서버 내부의 편집 입력. 공개 HTTP 필드와 응답 형식은 API 업무에서 정한다. */
public record RoutineCommand(String name, List<Routine.ExerciseInput> exercises) {
    public RoutineCommand {
        if (exercises != null) {
            exercises = Collections.unmodifiableList(new ArrayList<>(exercises));
        }
    }
}

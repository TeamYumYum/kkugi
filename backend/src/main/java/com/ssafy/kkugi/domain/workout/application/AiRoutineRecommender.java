package com.ssafy.kkugi.domain.workout.application;

import com.ssafy.kkugi.domain.workout.model.BodyPart;
import com.ssafy.kkugi.domain.workout.model.ExerciseRecordType;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

/**
 * 설문과 후보 운동으로 한 주 루틴을 추천받는 포트(REQ-WORKOUT-01, D54, S15P31E101-573). 계약은 FastAPI {@code
 * ai/app/schemas/routine_recommendation.py}다. 실패(오류 응답, 시간 초과, 모양이 다른 본문)는 빈 값이다. 값의 범위와 후보 포함 여부는
 * 서비스가 다시 확인한다.
 */
public interface AiRoutineRecommender {
    Optional<Recommendation> recommend(Request request);

    record Request(Survey survey, Profile profile, List<Candidate> candidates) {}

    /** 직접 입력과 자유 입력은 비어 있으면 null이다. */
    record Survey(
            int timesPerWeek,
            Style style,
            Goal goal,
            String goalNote,
            List<BodyPart> focusBodyParts,
            List<BodyPart> excludedBodyParts,
            List<DiscomfortArea> discomfortAreas,
            String discomfortNote,
            SessionLength sessionLength,
            Experience experience,
            String freeText) {}

    /** 성별과 활동량은 Member 공개 조회의 값 이름 그대로다. */
    record Profile(String gender, BigDecimal weightKg, String activityLevel) {}

    record Candidate(
            long exerciseId, String name, BodyPart bodyPart, ExerciseRecordType recordType) {}

    record Recommendation(
            List<RecommendedRoutine> routines,
            String comment,
            boolean needsMedicalNotice,
            String model) {}

    record RecommendedRoutine(String name, int timesPerWeek, List<RecommendedExercise> exercises) {}

    record RecommendedExercise(
            long exerciseId, int sets, Integer reps, Integer durationSeconds, int restSeconds) {}

    /** 운동 방식. 규칙 추천의 {@code WorkoutStyle}과 달리 "상관없음"이 있다. */
    enum Style {
        FULL_BODY,
        SPLIT,
        ANY
    }

    /** 목표. CUSTOM이면 직접 입력이 있다. */
    enum Goal {
        STRENGTH,
        WEIGHT_LOSS,
        ENDURANCE,
        HEALTH,
        CUSTOM
    }

    /** 통증이나 불편한 곳. CUSTOM이면 직접 입력이 있다. */
    enum DiscomfortArea {
        NECK,
        SHOULDER,
        ELBOW,
        WRIST,
        LOWER_BACK,
        KNEE,
        ANKLE,
        CUSTOM
    }

    /** 한 번의 운동 시간. */
    enum SessionLength {
        UP_TO_30,
        FROM_30_TO_45,
        FROM_45_TO_60,
        OVER_60
    }

    /** 운동 경력. */
    enum Experience {
        NONE,
        UNDER_6_MONTHS,
        FROM_6_MONTHS_TO_2_YEARS,
        OVER_2_YEARS
    }
}

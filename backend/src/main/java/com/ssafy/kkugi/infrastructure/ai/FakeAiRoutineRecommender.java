package com.ssafy.kkugi.infrastructure.ai;

import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender;
import com.ssafy.kkugi.domain.workout.model.ExerciseRecordType;
import java.util.List;
import java.util.Optional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** 로컬 개발용. 빼지 않은 부위의 앞 후보 6개로 루틴 하나를 만든다(S15P31E101-573 플랜 결정 12). */
@Component
@ConditionalOnProperty(name = "kkugi.ai.routine-recommendation.fake.enabled", havingValue = "true")
public class FakeAiRoutineRecommender implements AiRoutineRecommender {
    @Override
    public Optional<Recommendation> recommend(Request request) {
        List<RecommendedExercise> exercises =
                request.candidates().stream()
                        .filter(c -> !request.survey().excludedBodyParts().contains(c.bodyPart()))
                        .limit(6)
                        .map(
                                c ->
                                        c.recordType() == ExerciseRecordType.DURATION
                                                ? new RecommendedExercise(
                                                        c.exerciseId(), 3, null, 60, 60)
                                                : new RecommendedExercise(
                                                        c.exerciseId(), 3, 10, null, 60))
                        .toList();
        if (exercises.isEmpty()) return Optional.empty();
        return Optional.of(
                new Recommendation(
                        List.of(
                                new RecommendedRoutine(
                                        "AI 전신", request.survey().timesPerWeek(), exercises)),
                        "로컬 가짜 추천이다.",
                        !request.survey().discomfortAreas().isEmpty()
                                || request.survey().freeText() != null,
                        "local-fake"));
    }
}

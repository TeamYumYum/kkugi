package com.ssafy.kkugi.infrastructure.ai;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender;
import com.ssafy.kkugi.global.properties.AiProperties;
import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

/**
 * FastAPI {@code POST /ai/routine/recommendation}(S15P31E101-574 계약)을 부른다. 요청은 snake_case다. 읽기 제한은
 * {@code kkugi.ai.routine-recommendation-read-timeout} 기본 55초다(nginx 60초보다 짧다). 오류 본문과 설문은 결과와 로그에
 * 담지 않는다. 자유 입력에 수술·통증 내용이 있을 수 있기 때문이다.
 */
@Slf4j
@Component
@ConditionalOnProperty(
        name = "kkugi.ai.routine-recommendation.fake.enabled",
        havingValue = "false",
        matchIfMissing = true)
public class FastApiRoutineRecommender implements AiRoutineRecommender {
    private final RestClient client;

    @Autowired
    public FastApiRoutineRecommender(AiProperties properties) {
        this(RestClient.builder().requestFactory(factory(properties)), properties);
    }

    FastApiRoutineRecommender(RestClient.Builder builder, AiProperties properties) {
        client = builder.baseUrl(properties.baseUrl()).build();
    }

    @Override
    public Optional<Recommendation> recommend(Request request) {
        try {
            WireResponse response =
                    client.post()
                            .uri("/ai/routine/recommendation")
                            .contentType(MediaType.APPLICATION_JSON)
                            .body(WireRequest.from(request))
                            .retrieve()
                            .body(WireResponse.class);
            Optional<Recommendation> result =
                    Optional.ofNullable(response).map(WireResponse::toRecommendation);
            if (result.isEmpty()) {
                log.warn("AI routine recommendation returned an unexpected body.");
            }
            return result;
        } catch (HttpStatusCodeException e) {
            log.warn("AI routine recommendation failed. status={}", e.getStatusCode().value());
            return Optional.empty();
        } catch (RestClientException | IllegalArgumentException e) {
            log.warn(
                    "AI routine recommendation operation failed. cause={}",
                    e.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    private static JdkClientHttpRequestFactory factory(AiProperties properties) {
        HttpClient http =
                HttpClient.newBuilder()
                        .version(HttpClient.Version.HTTP_1_1)
                        .connectTimeout(properties.connectTimeout())
                        .build();
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(http);
        factory.setReadTimeout(properties.routineRecommendationReadTimeout());
        return factory;
    }

    record WireRequest(WireSurvey survey, WireProfile profile, List<WireCandidate> candidates) {
        static WireRequest from(Request request) {
            Survey s = request.survey();
            return new WireRequest(
                    new WireSurvey(
                            s.timesPerWeek(),
                            s.style().name(),
                            s.goal().name(),
                            s.goalNote(),
                            s.focusBodyParts().stream().map(Enum::name).toList(),
                            s.excludedBodyParts().stream().map(Enum::name).toList(),
                            s.discomfortAreas().stream().map(Enum::name).toList(),
                            s.discomfortNote(),
                            s.sessionLength().name(),
                            s.experience().name(),
                            s.freeText()),
                    new WireProfile(
                            request.profile().gender(),
                            request.profile().weightKg(),
                            request.profile().activityLevel()),
                    request.candidates().stream()
                            .map(
                                    c ->
                                            new WireCandidate(
                                                    c.exerciseId(),
                                                    c.name(),
                                                    c.bodyPart().name(),
                                                    c.recordType().name()))
                            .toList());
        }
    }

    record WireSurvey(
            @JsonProperty("times_per_week") int timesPerWeek,
            String style,
            String goal,
            @JsonProperty("goal_note") String goalNote,
            @JsonProperty("focus_body_parts") List<String> focusBodyParts,
            @JsonProperty("excluded_body_parts") List<String> excludedBodyParts,
            @JsonProperty("discomfort_areas") List<String> discomfortAreas,
            @JsonProperty("discomfort_note") String discomfortNote,
            @JsonProperty("session_length") String sessionLength,
            String experience,
            @JsonProperty("free_text") String freeText) {}

    record WireProfile(
            String gender,
            @JsonProperty("weight_kg") BigDecimal weightKg,
            @JsonProperty("activity_level") String activityLevel) {}

    record WireCandidate(
            @JsonProperty("exercise_id") long exerciseId,
            String name,
            @JsonProperty("body_part") String bodyPart,
            @JsonProperty("record_type") String recordType) {}

    /** 응답. 필수 칸이 비면 모양이 다른 본문으로 보고 null을 돌려준다. 범위 확인은 서비스가 한다. */
    record WireResponse(
            List<WireRoutine> routines,
            String comment,
            @JsonProperty("needs_medical_notice") Boolean needsMedicalNotice,
            String model) {
        Recommendation toRecommendation() {
            if (routines == null
                    || comment == null
                    || needsMedicalNotice == null
                    || model == null) {
                return null;
            }
            List<RecommendedRoutine> converted = new ArrayList<>();
            for (WireRoutine routine : routines) {
                if (routine == null
                        || routine.name() == null
                        || routine.timesPerWeek() == null
                        || routine.exercises() == null) {
                    return null;
                }
                List<RecommendedExercise> exercises = new ArrayList<>();
                for (WireExercise e : routine.exercises()) {
                    if (e == null
                            || e.exerciseId() == null
                            || e.sets() == null
                            || e.restSeconds() == null) {
                        return null;
                    }
                    exercises.add(
                            new RecommendedExercise(
                                    e.exerciseId(),
                                    e.sets(),
                                    e.reps(),
                                    e.durationSeconds(),
                                    e.restSeconds()));
                }
                converted.add(
                        new RecommendedRoutine(routine.name(), routine.timesPerWeek(), exercises));
            }
            return new Recommendation(converted, comment, needsMedicalNotice, model);
        }
    }

    record WireRoutine(
            String name,
            @JsonProperty("times_per_week") Integer timesPerWeek,
            List<WireExercise> exercises) {}

    record WireExercise(
            @JsonProperty("exercise_id") Long exerciseId,
            Integer sets,
            Integer reps,
            @JsonProperty("duration_seconds") Integer durationSeconds,
            @JsonProperty("rest_seconds") Integer restSeconds) {}
}

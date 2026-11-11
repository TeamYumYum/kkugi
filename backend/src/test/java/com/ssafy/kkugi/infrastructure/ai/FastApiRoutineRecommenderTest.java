package com.ssafy.kkugi.infrastructure.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Candidate;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.DiscomfortArea;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Experience;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Goal;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Profile;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Recommendation;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.RecommendedExercise;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.RecommendedRoutine;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Request;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.SessionLength;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Style;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Survey;
import com.ssafy.kkugi.domain.workout.model.BodyPart;
import com.ssafy.kkugi.domain.workout.model.ExerciseRecordType;
import com.ssafy.kkugi.global.properties.AiProperties;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

/**
 * 플랜 S15P31E101-573 인수 테스트 T17. 계약은 S15P31E101-574 {@code
 * ai/app/schemas/routine_recommendation.py}다.
 */
@ExtendWith(OutputCaptureExtension.class)
class FastApiRoutineRecommenderTest {
    private static final String URL = "http://ai.test/ai/routine/recommendation";
    private static final Request REQUEST =
            new Request(
                    new Survey(
                            3,
                            Style.ANY,
                            Goal.CUSTOM,
                            "허리 강화",
                            List.of(BodyPart.CORE),
                            List.of(BodyPart.ARM),
                            List.of(DiscomfortArea.KNEE, DiscomfortArea.CUSTOM),
                            "발가락",
                            SessionLength.FROM_30_TO_45,
                            Experience.UNDER_6_MONTHS,
                            "무릎 수술을 했다"),
                    new Profile("FEMALE", new BigDecimal("60.5"), "LIGHT"),
                    List.of(
                            new Candidate(1, "크런치", BodyPart.CORE, ExerciseRecordType.REPS),
                            new Candidate(
                                    2, "러닝머신", BodyPart.CARDIO, ExerciseRecordType.DURATION)));

    private MockRestServiceServer server;
    private FastApiRoutineRecommender client;

    @BeforeEach
    void setup() {
        var builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client =
                new FastApiRoutineRecommender(
                        builder,
                        new AiProperties(
                                "http://ai.test", Duration.ofSeconds(2), Duration.ofSeconds(10)));
    }

    @Test
    void 요청은_snake_case이고_결과를_바꾼다() {
        server.expect(requestTo(URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(
                        content()
                                .json(
                                        """
                {"survey":{"times_per_week":3,"style":"ANY","goal":"CUSTOM","goal_note":"허리 강화",
                  "focus_body_parts":["CORE"],"excluded_body_parts":["ARM"],"discomfort_areas":["KNEE","CUSTOM"],
                  "discomfort_note":"발가락","session_length":"FROM_30_TO_45","experience":"UNDER_6_MONTHS",
                  "free_text":"무릎 수술을 했다"},
                 "profile":{"gender":"FEMALE","weight_kg":60.5,"activity_level":"LIGHT"},
                 "candidates":[{"exercise_id":1,"name":"크런치","body_part":"CORE","record_type":"REPS"},
                               {"exercise_id":2,"name":"러닝머신","body_part":"CARDIO","record_type":"DURATION"}]}
                """,
                                        true))
                .andRespond(
                        withSuccess(
                                """
                                {"routines":[{"name":"코어","times_per_week":3,"exercises":[
                                  {"exercise_id":1,"sets":3,"reps":12,"duration_seconds":null,"rest_seconds":60},
                                  {"exercise_id":2,"sets":1,"reps":null,"duration_seconds":900,"rest_seconds":0}]}],
                                 "comment":"코어 위주다.","needs_medical_notice":true,"model":"claude"}
                                """,
                                MediaType.APPLICATION_JSON));

        assertThat(client.recommend(REQUEST))
                .contains(
                        new Recommendation(
                                List.of(
                                        new RecommendedRoutine(
                                                "코어",
                                                3,
                                                List.of(
                                                        new RecommendedExercise(1, 3, 12, null, 60),
                                                        new RecommendedExercise(
                                                                2, 1, null, 900, 0)))),
                                "코어 위주다.",
                                true,
                                "claude"));
        server.verify();
    }

    @Test
    void 오류_응답은_실패이고_본문을_남기지_않는다(CapturedOutput output) {
        for (HttpStatus status :
                List.of(
                        HttpStatus.valueOf(422),
                        HttpStatus.BAD_GATEWAY,
                        HttpStatus.SERVICE_UNAVAILABLE)) {
            server.reset();
            server.expect(requestTo(URL))
                    .andRespond(
                            withStatus(status)
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .body("{\"detail\":\"private upstream body\"}"));
            assertThat(client.recommend(REQUEST)).isEmpty();
            server.verify();
        }
        assertThat(output.getAll()).doesNotContain("private upstream body").doesNotContain("무릎 수술");
    }

    @Test
    void 시간_초과는_실패다() {
        server.expect(requestTo(URL))
                .andRespond(withException(new java.net.SocketTimeoutException("private body")));
        assertThat(client.recommend(REQUEST)).isEmpty();
        server.verify();
    }

    @Test
    void 모양이_다른_본문은_실패다(CapturedOutput output) {
        for (String body :
                List.of(
                        "broken",
                        "{}",
                        "{\"routines\":[{\"name\":\"a\",\"times_per_week\":1}],\"comment\":\"c\",\"needs_medical_notice\":false,\"model\":\"m\"}",
                        "{\"routines\":[{\"name\":\"a\",\"times_per_week\":1,\"exercises\":[{\"exercise_id\":1}]}],\"comment\":\"c\",\"needs_medical_notice\":false,\"model\":\"m\"}",
                        "{\"routines\":[],\"comment\":\"private comment\",\"model\":\"m\"}")) {
            server.reset();
            server.expect(requestTo(URL)).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
            assertThat(client.recommend(REQUEST)).isEqualTo(Optional.empty());
            server.verify();
        }
        assertThat(output.getAll()).doesNotContain("private comment");
    }

    @Test
    void 읽기_제한은_기본_55초다() {
        assertThat(
                        new AiProperties(
                                        "http://ai.test",
                                        Duration.ofSeconds(2),
                                        Duration.ofSeconds(10))
                                .routineRecommendationReadTimeout())
                .isEqualTo(Duration.ofSeconds(55));
    }
}

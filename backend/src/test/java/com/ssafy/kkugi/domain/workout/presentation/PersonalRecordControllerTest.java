package com.ssafy.kkugi.domain.workout.presentation;

import static com.ssafy.kkugi.domain.workout.WorkoutRecordFixtures.END;
import static com.ssafy.kkugi.domain.workout.WorkoutRecordFixtures.NOW;
import static com.ssafy.kkugi.domain.workout.WorkoutRecordFixtures.data;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.domain.workout.model.*;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 종목별 현재 PR 조회 HTTP 응답을 검증한다(REQ-WORKOUT-31). 플랜 T6-T9. */
@SpringBootTest
@AutoConfigureMockMvc
class PersonalRecordControllerTest {
    private static final long A = 563_001L;
    private static final long B = 563_002L;
    private static final String BASE = "/api/v1/personal-records";
    @Autowired MockMvc mvc;
    @Autowired WorkoutSessionRepository sessions;
    @Autowired PersonalRecordRepository personalRecords;
    @Autowired ExerciseRepository catalog;
    @Autowired JdbcTemplate jdbc;
    @Autowired JwtTokenService tokens;
    @MockitoBean MemberOnboardingStatus onboarding;
    private long exerciseId;
    private long sessionId;

    // 테스트 application.yml이 운영 파일을 가리므로 실제 운영 Jackson 설정만 가져온다.
    @DynamicPropertySource
    static void productionJacksonProperties(DynamicPropertyRegistry registry) throws IOException {
        for (var source :
                new YamlPropertySourceLoader()
                        .load(
                                "production-jackson",
                                new FileSystemResource("src/main/resources/application.yml"))) {
            if (source instanceof EnumerablePropertySource<?> properties) {
                for (String name : properties.getPropertyNames()) {
                    if (name.startsWith("spring.jackson.")) {
                        registry.add(name, () -> properties.getProperty(name));
                    }
                }
            }
        }
    }

    @BeforeEach
    void setup() {
        given(onboarding.isOnboarded(anyLong())).willReturn(true);
        exerciseId =
                catalog.saveAndFlush(
                                new Exercise(
                                        "p563",
                                        "벤치프레스",
                                        "Bench Press",
                                        BodyPart.CHEST,
                                        Equipment.BARBELL,
                                        true,
                                        new ExerciseRecordingPolicy(
                                                ExerciseRecordType.WEIGHT_REPS,
                                                ExerciseWeightType.EXTERNAL)))
                        .getId();
        sessionId =
                sessions.saveAndFlush(
                                WorkoutSession.complete(
                                        A, UUID.randomUUID(), data(exerciseId), NOW))
                        .getId();
    }

    @AfterEach
    void cleanup() {
        jdbc.update("delete from personal_record where member_id in (?, ?)", A, B);
        String sessionsOf = "select id from workout_session where member_id in (?, ?)";
        String recordsOf = "select id from workout_record where session_id in (" + sessionsOf + ")";
        String exercisesOf =
                "select id from workout_record_exercise where record_id in (" + recordsOf + ")";
        jdbc.update(
                "delete from workout_record_set where record_exercise_id in (" + exercisesOf + ")",
                A,
                B);
        jdbc.update("delete from workout_record_exercise where id in (" + exercisesOf + ")", A, B);
        jdbc.update("delete from workout_record where id in (" + recordsOf + ")", A, B);
        jdbc.update("delete from workout_session where member_id in (?, ?)", A, B);
        jdbc.update("delete from exercise where source_id = ?", "p563");
    }

    // 플랜 T6. 횟수별 현재 PR과 카탈로그의 종목 이름이 함께 온다. 남의 PR은 섞이지 않는다
    @Test
    void returnsCurrentRecordsWithExerciseName() throws Exception {
        insert(A, 5, "100", PersonalRecord.Kind.BASELINE, END);
        insert(A, 5, "110", PersonalRecord.Kind.RECORD, END.plusDays(1));
        insert(A, 10, "80", PersonalRecord.Kind.BASELINE, END);
        insert(B, 5, "300", PersonalRecord.Kind.RECORD, END);

        JsonNode body = payload(call(get(BASE).param("exerciseId", String.valueOf(exerciseId)), A));

        assertThat(fieldNames(body))
                .containsExactlyInAnyOrder("exerciseId", "exerciseName", "records");
        assertThat(body.path("exerciseId").asLong()).isEqualTo(exerciseId);
        assertThat(body.path("exerciseName").asText()).isEqualTo("벤치프레스");
        JsonNode records = body.path("records");
        assertThat(records.size()).isEqualTo(2);
        assertThat(fieldNames(records.get(0)))
                .containsExactlyInAnyOrder("reps", "weightKg", "kind", "achievedAt", "sessionId");
        // 플랜 S15P31E101-643 T8. 그 PR을 세운 세션 ID가 온다
        assertThat(records.get(0).path("sessionId").asLong()).isEqualTo(sessionId);
        assertThat(records.get(1).path("sessionId").asLong()).isEqualTo(sessionId);
        assertThat(records.get(0).path("reps").asInt()).isEqualTo(5);
        assertThat(records.get(0).path("weightKg").decimalValue()).isEqualByComparingTo("110");
        // 업로드 응답과 같은 모양이어야 한다. DECIMAL(8,2)라 꼬리 0을 떼지 않으면 110.00이 나간다(리뷰 R2)
        assertThat(records.get(0).path("weightKg").asText()).isEqualTo("110");
        assertThat(records.get(0).path("kind").asText()).isEqualTo("RECORD");
        assertThat(OffsetDateTime.parse(records.get(0).path("achievedAt").asText()))
                .isEqualTo(END.plusDays(1).atZone(WorkoutRecordData.SEOUL).toOffsetDateTime());
        assertThat(records.get(1).path("reps").asInt()).isEqualTo(10);
        assertThat(records.get(1).path("weightKg").decimalValue()).isEqualByComparingTo("80");
        assertThat(records.get(1).path("weightKg").asText()).isEqualTo("80");
        assertThat(records.get(1).path("kind").asText()).isEqualTo("BASELINE");
    }

    // 플랜 S15P31E101-643 T9. 같은 횟수의 PR을 두 세션에서 세우면 현재 PR의 세션 ID는 더 무거운 기록의 세션이다
    @Test
    void sessionIdPointsToTheRecordSession() throws Exception {
        long later =
                sessions.saveAndFlush(
                                WorkoutSession.complete(
                                        A, UUID.randomUUID(), data(exerciseId), NOW))
                        .getId();
        insert(A, sessionId, 5, "100", PersonalRecord.Kind.BASELINE, END);
        insert(A, later, 5, "105", PersonalRecord.Kind.RECORD, END.plusDays(1));

        JsonNode records =
                payload(call(get(BASE).param("exerciseId", String.valueOf(exerciseId)), A))
                        .path("records");

        assertThat(records.size()).isEqualTo(1);
        assertThat(records.get(0).path("weightKg").asText()).isEqualTo("105");
        assertThat(records.get(0).path("sessionId").asLong()).isEqualTo(later);
    }

    // 플랜 T6. PR이 하나도 없으면 빈 배열로 200이다
    @Test
    void returnsEmptyRecords() throws Exception {
        JsonNode body = payload(call(get(BASE).param("exerciseId", String.valueOf(exerciseId)), A));

        assertThat(body.path("records").isArray()).isTrue();
        assertThat(body.path("records").isEmpty()).isTrue();
    }

    // 플랜 T7. 토큰이 없으면 401이다
    @Test
    void requiresAuthentication() throws Exception {
        error(
                mvc.perform(get(BASE).param("exerciseId", String.valueOf(exerciseId))),
                401,
                "UNAUTHORIZED");
    }

    // 플랜 T8. 온보딩 전 회원은 403이다
    @Test
    void blocksNotOnboardedMembers() throws Exception {
        given(onboarding.isOnboarded(A)).willReturn(false);

        error(
                call(get(BASE).param("exerciseId", String.valueOf(exerciseId)), A),
                403,
                "MEMBER_NOT_ONBOARDED");
    }

    // 플랜 T9. 종목 ID가 0 이하거나 없거나 숫자가 아니면 400 INVALID_INPUT이다
    @Test
    void rejectsInvalidExerciseId() throws Exception {
        error(call(get(BASE).param("exerciseId", "-1"), A), 400, "INVALID_INPUT");
        error(call(get(BASE).param("exerciseId", "0"), A), 400, "INVALID_INPUT");
        error(call(get(BASE), A), 400, "INVALID_INPUT");
        error(call(get(BASE).param("exerciseId", "abc"), A), 400, "INVALID_INPUT");
    }

    @Test
    void apiDocsDescribePersonalRecordOperation() throws Exception {
        JsonNode root = json(mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()));
        JsonNode operation = root.path("paths").path(BASE).path("get");
        assertThat(operation.path("operationId").asText()).isEqualTo("getPersonalRecords");
        for (String code : List.of("400", "401", "403")) {
            assertThat(
                            operation
                                    .path("responses")
                                    .path(code)
                                    .path("content")
                                    .path("application/json")
                                    .path("schema")
                                    .path("$ref")
                                    .asText())
                    .as(code)
                    .isEqualTo("#/components/schemas/ApiResponseVoid");
        }
        assertThat(operation.path("responses").path("200").path("content").has("application/json"))
                .isTrue();
        JsonNode parameters = operation.path("parameters");
        assertThat(parameters.size()).isEqualTo(1);
        assertThat(parameters.get(0).path("name").asText()).isEqualTo("exerciseId");
        assertThat(parameters.get(0).path("required").asBoolean()).isTrue();
        JsonNode schema =
                root.path("components").path("schemas").path("PersonalRecordListResponse");
        assertThat(schema.path("properties").has("memberId")).isFalse();
        assertThat(schema.path("properties").has("records")).isTrue();
    }

    private void insert(
            long member, int reps, String weight, PersonalRecord.Kind kind, LocalDateTime at) {
        insert(member, sessionId, reps, weight, kind, at);
    }

    private void insert(
            long member,
            long session,
            int reps,
            String weight,
            PersonalRecord.Kind kind,
            LocalDateTime at) {
        personalRecords.insertPersonalRecordIfAbsent(
                member,
                session,
                new PersonalRecordJudge.Candidate(
                        new PersonalRecordJudge.Key(exerciseId, reps),
                        "벤치프레스",
                        new BigDecimal(weight),
                        at),
                kind);
    }

    private ResultActions call(MockHttpServletRequestBuilder request, long member)
            throws Exception {
        return mvc.perform(
                request.header(
                        HttpHeaders.AUTHORIZATION,
                        "Bearer "
                                + tokens.createAccessToken(
                                        new AuthenticatedMember(member, MemberRole.USER),
                                        UUID.randomUUID().toString())));
    }

    private static void error(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.error.code").value(code));
    }

    private static JsonNode json(ResultActions result) throws Exception {
        return JsonMapper.builder()
                .build()
                .readTree(
                        result.andReturn()
                                .getResponse()
                                .getContentAsString(StandardCharsets.UTF_8));
    }

    private static JsonNode payload(ResultActions result) throws Exception {
        return json(result.andExpect(status().isOk())).path("data");
    }

    private static List<String> fieldNames(JsonNode node) {
        return node.propertyNames().stream().toList();
    }
}

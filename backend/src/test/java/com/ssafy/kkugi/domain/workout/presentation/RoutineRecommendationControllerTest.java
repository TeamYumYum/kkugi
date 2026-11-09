package com.ssafy.kkugi.domain.workout.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doCallRealMethod;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.domain.member.application.MemberProfileQueryService;
import com.ssafy.kkugi.domain.member.application.MemberProfileSnapshot;
import com.ssafy.kkugi.domain.workout.application.RoutineService;
import com.ssafy.kkugi.domain.workout.model.Equipment;
import com.ssafy.kkugi.domain.workout.model.Exercise;
import com.ssafy.kkugi.domain.workout.model.ExerciseRecordType;
import com.ssafy.kkugi.domain.workout.model.ExerciseRecordingPolicy;
import com.ssafy.kkugi.domain.workout.model.ExerciseRepository;
import com.ssafy.kkugi.domain.workout.model.ExerciseWeightType;
import com.ssafy.kkugi.domain.workout.model.RoutineRecommender;
import com.ssafy.kkugi.domain.workout.model.WorkoutStyle;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 실제 서비스 트랜잭션과 H2로 추천 API를 확인한다. 플랜 T10-T17. 운동은 추천 묶음의 원본 번호로 넣고 9001은 꺼서 제공 중단 운동이 빠지는지 본다. */
@SpringBootTest
@AutoConfigureMockMvc
class RoutineRecommendationControllerTest {
    private static final long A = 97001L;
    private static final String BASE = "/api/v1/routine-recommendations";
    @Autowired MockMvc mvc;
    @Autowired ExerciseRepository catalog;
    @Autowired JdbcTemplate jdbc;
    @Autowired JwtTokenService tokens;
    @MockitoBean MemberOnboardingStatus onboarding;
    @MockitoBean MemberProfileQueryService profiles;
    @MockitoSpyBean RoutineService routineService;
    private final Map<String, Long> ids = new HashMap<>();

    @BeforeEach
    void setup() {
        given(onboarding.isOnboarded(anyLong())).willReturn(true);
        given(profiles.findProfile(anyLong()))
                .willReturn(
                        Optional.of(
                                new MemberProfileSnapshot(null, null, null, null, "LOSE", null)));
        RoutineRecommender.recommend(3, WorkoutStyle.FULL_BODY, null).stream()
                .flatMap(r -> r.exercises().stream())
                .collect(Collectors.toMap(e -> e.sourceId(), e -> e, (left, right) -> left))
                .values()
                .forEach(
                        e ->
                                ids.put(
                                        e.sourceId(),
                                        catalog.saveAndFlush(
                                                        new Exercise(
                                                                e.sourceId(),
                                                                "이름" + e.sourceId(),
                                                                "name" + e.sourceId(),
                                                                e.bodyPart(),
                                                                Equipment.MACHINE,
                                                                !e.sourceId().equals("9001"),
                                                                new ExerciseRecordingPolicy(
                                                                        e.recordType(),
                                                                        e.recordType()
                                                                                        == ExerciseRecordType
                                                                                                .WEIGHT_REPS
                                                                                ? ExerciseWeightType
                                                                                        .EXTERNAL
                                                                                : ExerciseWeightType
                                                                                        .NONE)))
                                                .getId()));
    }

    @AfterEach
    void cleanup() {
        jdbc.update(
                "delete from routine_set_target where routine_exercise_id in (select id from routine_exercise where routine_id in (select id from routine where member_id = ?))",
                A);
        jdbc.update(
                "delete from routine_exercise where routine_id in (select id from routine where member_id = ?)",
                A);
        jdbc.update("delete from routine where member_id = ?", A);
        for (String sourceId : ids.keySet()) {
            jdbc.update("delete from exercise where source_id = ?", sourceId);
        }
    }

    @Test
    void 미리보기를_돌려준다() throws Exception {
        JsonNode data =
                data(
                        mvc.perform(
                                        auth(
                                                get(BASE)
                                                        .param("timesPerWeek", "3")
                                                        .param("style", "FULL_BODY")))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.success").value(true)));
        assertThat(data.path("style").asText()).isEqualTo("FULL_BODY");
        assertThat(data.path("healthGoal").asText()).isEqualTo("LOSE");
        JsonNode routines = data.path("routines");
        assertThat(routines.size()).isEqualTo(3);
        assertThat(routines.get(0).path("key").asText()).isEqualTo("FULL_A");
        assertThat(routines.get(0).path("name").asText()).isEqualTo("전신 A");
        assertThat(routines.get(0).path("timesPerWeek").asInt()).isEqualTo(1);
        JsonNode exercises = routines.get(0).path("exercises");
        assertThat(exercises.size()).isEqualTo(6);
        JsonNode first = exercises.get(0);
        assertThat(first.path("slot").asInt()).isEqualTo(1);
        assertThat(first.path("exerciseId").asLong()).isEqualTo(ids.get("0122"));
        assertThat(first.path("nameKo").asText()).isEqualTo("이름0122");
        assertThat(first.path("recordType").asText()).isEqualTo("WEIGHT_REPS");
        assertThat(first.path("bodyPart").asText()).isEqualTo("LOWER_BODY");
        assertThat(fieldNames(first))
                .containsExactlyInAnyOrder(
                        "slot", "exerciseId", "nameKo", "bodyPart", "recordType");
        StreamSupport.stream(routines.spliterator(), false)
                .flatMap(r -> StreamSupport.stream(r.path("exercises").spliterator(), false))
                .forEach(
                        e ->
                                assertThat(e.path("exerciseId").asLong())
                                        .isNotEqualTo(ids.get("9001")));
    }

    @Test
    void 잘못된_쿼리는_400() throws Exception {
        String[][] queries = {
            {"0", "FULL_BODY"},
            {"8", "FULL_BODY"},
            {"abc", "FULL_BODY"},
            {null, "FULL_BODY"},
            {"3", "FOO"},
            {"3", null}
        };
        for (String[] query : queries) {
            MockHttpServletRequestBuilder request = get(BASE);
            if (query[0] != null) request.param("timesPerWeek", query[0]);
            if (query[1] != null) request.param("style", query[1]);
            error(mvc.perform(auth(request)), 400, "INVALID_INPUT");
        }
    }

    @Test
    void 저장하면_내_루틴에_보인다() throws Exception {
        String body =
                """
                {"routines":[
                  {"key":"FULL_A","exercises":[{"slot":1,"exerciseId":%d},{"slot":6,"exerciseId":%d}]},
                  {"key":"FULL_B","exercises":[{"slot":1,"exerciseId":%d}]}
                ]}
                """
                        .formatted(ids.get("0122"), ids.get("0291"), ids.get("0118"));
        JsonNode items =
                data(save(body)
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.success").value(true)))
                        .path("items");
        assertThat(items.size()).isEqualTo(2);
        assertThat(items.get(0).path("name").asText()).isEqualTo("전신 A");
        JsonNode squat = items.get(0).path("exercises").get(0);
        assertThat(squat.path("restSeconds").asInt()).isEqualTo(120);
        assertThat(squat.path("targets").size()).isEqualTo(3);
        assertThat(squat.path("targets").get(0).path("targetReps").asInt()).isEqualTo(10);
        assertThat(squat.path("targets").get(0).path("targetWeightKg").decimalValue().signum())
                .isZero();
        JsonNode crunch = items.get(0).path("exercises").get(1);
        assertThat(crunch.path("restSeconds").asInt()).isEqualTo(60);
        assertThat(crunch.path("targets").size()).isEqualTo(2);
        assertThat(crunch.path("targets").get(0).path("targetReps").asInt()).isEqualTo(12);

        JsonNode listed =
                data(mvc.perform(auth(get("/api/v1/routines"))).andExpect(status().isOk()))
                        .path("items");
        assertThat(listed.size()).isEqualTo(2);
    }

    @Test
    void 토큰이_없으면_401() throws Exception {
        error(
                mvc.perform(get(BASE).param("timesPerWeek", "3").param("style", "FULL_BODY")),
                401,
                "UNAUTHORIZED");
        error(
                mvc.perform(
                        post(BASE + "/routines")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(oneRoutine("FULL_A", ids.get("0122")))),
                401,
                "UNAUTHORIZED");
        assertThat(routineCount()).isZero();
    }

    @Test
    void 온보딩_전이면_403() throws Exception {
        given(onboarding.isOnboarded(A)).willReturn(false);
        error(
                mvc.perform(auth(get(BASE).param("timesPerWeek", "3").param("style", "FULL_BODY"))),
                403,
                "MEMBER_NOT_ONBOARDED");
        error(save(oneRoutine("FULL_A", ids.get("0122"))), 403, "MEMBER_NOT_ONBOARDED");
        assertThat(routineCount()).isZero();
    }

    @Test
    void 한_루틴이_실패하면_아무것도_저장하지_않는다() throws Exception {
        String body =
                """
                {"routines":[
                  {"key":"FULL_A","exercises":[{"slot":1,"exerciseId":%d}]},
                  {"key":"FULL_B","exercises":[{"slot":1,"exerciseId":999999999}]}
                ]}
                """
                        .formatted(ids.get("0122"));
        error(save(body), 400, "WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE");
        error(
                save(oneRoutine("FULL_A", ids.get("9001"))),
                400,
                "WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE");
        assertThat(routineCount()).isZero();
    }

    @Test
    void 두_번째_루틴_저장이_실패하면_첫_루틴도_되돌린다() throws Exception {
        doCallRealMethod()
                .doThrow(new BusinessException(ErrorCode.WORKOUT_ROUTINE_INVALID))
                .when(routineService)
                .create(anyLong(), any());
        String body =
                """
                {"routines":[
                  {"key":"FULL_A","exercises":[{"slot":1,"exerciseId":%d}]},
                  {"key":"FULL_B","exercises":[{"slot":1,"exerciseId":%d}]}
                ]}
                """
                        .formatted(ids.get("0122"), ids.get("0118"));
        error(save(body), 400, "WORKOUT_ROUTINE_INVALID");
        assertThat(routineCount()).isZero();
    }

    @Test
    void 요청_크기_상한() throws Exception {
        String eleven =
                IntStream.range(0, 11)
                        .mapToObj(
                                i ->
                                        "{\"key\":\"K"
                                                + i
                                                + "\",\"exercises\":[{\"slot\":1,\"exerciseId\":1}]}")
                        .collect(Collectors.joining(",", "{\"routines\":[", "]}"));
        error(save(eleven), 400, "INVALID_INPUT");
        error(save("{\"routines\":[]}"), 400, "INVALID_INPUT");
        error(save("{\"routines\":[{\"key\":\"FULL_A\",\"exercises\":[]}]}"), 400, "INVALID_INPUT");
        error(
                save(
                        "{\"routines\":[{\"key\":\"NOPE\",\"exercises\":[{\"slot\":1,\"exerciseId\":1}]}]}"),
                400,
                "WORKOUT_ROUTINE_INVALID");
        assertThat(routineCount()).isZero();
    }

    @Test
    void OpenAPI에_두_경로와_style_enum이_있다() throws Exception {
        JsonNode root = json(mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()));
        JsonNode preview = root.path("paths").path(BASE).path("get");
        assertThat(preview.path("operationId").asText()).isEqualTo("previewRoutineRecommendation");
        JsonNode saveOp = root.path("paths").path(BASE + "/routines").path("post");
        assertThat(saveOp.path("operationId").asText()).isEqualTo("saveRecommendedRoutines");
        assertThat(saveOp.path("responses").has("200")).isTrue();
        assertThat(saveOp.path("responses").has("201")).isFalse();
        JsonNode style =
                StreamSupport.stream(preview.path("parameters").spliterator(), false)
                        .filter(p -> p.path("name").asText().equals("style"))
                        .findFirst()
                        .orElseThrow();
        assertThat(style.path("required").asBoolean()).isTrue();
        assertThat(strings(resolve(root, style.path("schema")).path("enum")))
                .containsExactly("FULL_BODY", "SPLIT");
        JsonNode routine =
                root.path("components").path("schemas").path("RecommendedRoutineResponse");
        assertThat(routine.path("properties").path("key").path("type").asText())
                .isEqualTo("string");
        assertThat(routine.path("properties").path("key").has("enum")).isFalse();
    }

    private ResultActions save(String body) throws Exception {
        return mvc.perform(
                auth(
                        post(BASE + "/routines")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body)));
    }

    private static String oneRoutine(String key, long exerciseId) {
        return "{\"routines\":[{\"key\":\"%s\",\"exercises\":[{\"slot\":1,\"exerciseId\":%d}]}]}"
                .formatted(key, exerciseId);
    }

    private long routineCount() {
        Long count =
                jdbc.queryForObject(
                        "select count(*) from routine where member_id = ?", Long.class, A);
        return count == null ? 0 : count;
    }

    private MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder request) {
        return request.header(
                HttpHeaders.AUTHORIZATION,
                "Bearer "
                        + tokens.createAccessToken(
                                new AuthenticatedMember(A, MemberRole.USER),
                                UUID.randomUUID().toString()));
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

    private static JsonNode data(ResultActions result) throws Exception {
        return json(result).path("data");
    }

    private static JsonNode resolve(JsonNode root, JsonNode node) {
        return node.has("$ref") ? root.at(node.path("$ref").asText().substring(1)) : node;
    }

    private static List<String> strings(JsonNode array) {
        return StreamSupport.stream(array.spliterator(), false).map(JsonNode::asText).toList();
    }

    private static List<String> fieldNames(JsonNode node) {
        return node.propertyNames().stream().toList();
    }
}

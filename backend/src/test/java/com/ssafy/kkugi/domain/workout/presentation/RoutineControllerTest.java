package com.ssafy.kkugi.domain.workout.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.domain.workout.application.RoutineCommand;
import com.ssafy.kkugi.domain.workout.application.RoutineQueryService;
import com.ssafy.kkugi.domain.workout.application.RoutineService;
import com.ssafy.kkugi.domain.workout.model.*;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.stream.StreamSupport;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 실제 서비스 트랜잭션이 종료된 뒤 HTTP 응답을 검증한다. 플랜 T1-T15·T17. */
@SpringBootTest
@AutoConfigureMockMvc
class RoutineControllerTest {
    private static final long A = 96001L;
    private static final long B = 96002L;
    private static final String BASE = "/api/v1/routines";
    @Autowired MockMvc mvc;
    @Autowired RoutineService service;
    @Autowired RoutineQueryService queries;
    @Autowired ExerciseRepository catalog;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager transactions;
    @Autowired JwtTokenService tokens;
    @MockitoBean MemberOnboardingStatus onboarding;
    private Long weightId;
    private Long repsId;
    private Long durationId;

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
        weightId = exercise("r96w", ExerciseRecordType.WEIGHT_REPS, ExerciseWeightType.EXTERNAL);
        repsId = exercise("r96r", ExerciseRecordType.REPS, ExerciseWeightType.NONE);
        durationId = exercise("r96d", ExerciseRecordType.DURATION, ExerciseWeightType.NONE);
    }

    @AfterEach
    void cleanup() {
        new TransactionTemplate(transactions)
                .executeWithoutResult(
                        status -> {
                            jdbc.update(
                                    "delete from routine_set_target where routine_exercise_id in (select id from routine_exercise where routine_id in (select id from routine where member_id in (?, ?)))",
                                    A,
                                    B);
                            jdbc.update(
                                    "delete from routine_exercise where routine_id in (select id from routine where member_id in (?, ?))",
                                    A,
                                    B);
                            jdbc.update("delete from routine where member_id in (?, ?)", A, B);
                            jdbc.update("delete from exercise where source_id like 'r96%'");
                        });
    }

    @ParameterizedTest
    @EnumSource(ExerciseRecordType.class)
    void createReturnsCreatedRoutine(ExerciseRecordType type) throws Exception {
        long exerciseId = idFor(type);
        String first = goalFor(type, 12);
        String second = goalFor(type, 8);
        String input =
                body(
                        "생성",
                        entry(null, exerciseId, "0", first, second),
                        entry(null, exerciseId, "120", second));
        ResultActions created =
                call(post(BASE), A, input)
                        .andExpect(status().isCreated())
                        .andExpect(jsonPath("$.success").value(true))
                        .andExpect(jsonPath("$.error").value((Object) null));
        JsonNode result = data(created);
        long id = result.path("id").asLong();
        assertThat(id).isPositive();
        Routine saved = queries.get(A, id);
        assertThat(saved.getMemberId()).isEqualTo(A);
        assertThat(saved.getExercises()).hasSize(2);
        assertThat(result.path("exercises").get(0).path("routineExerciseId").asLong()).isPositive();
        assertThat(result.path("exercises").get(1).path("routineExerciseId").asLong()).isPositive();
        assertThat(result.path("exercises").get(0).path("recordType").asText())
                .isEqualTo(type.name());
        assertThat(result.path("exercises").get(0).path("sortOrder").asInt()).isEqualTo(1);
        assertThat(result.path("exercises").get(1).path("sortOrder").asInt()).isEqualTo(2);
        assertThat(result.path("exercises").get(0).path("restSeconds").asInt()).isZero();
        assertThat(result.path("exercises").get(1).path("restSeconds").asInt()).isEqualTo(120);
        assertThat(result.path("exercises").get(0).path("targets").size()).isEqualTo(2);
        call(get(BASE + "/" + id), A, null).andExpect(status().isOk());
        created.andExpect(header().string(HttpHeaders.LOCATION, BASE + "/" + id));
        assertCreationTargets(result, type);
        assertCreationTargets(
                data(call(get(BASE + "/" + id), A, null).andExpect(status().isOk())), type);
        assertCreationTargets(
                data(call(put(BASE + "/" + id), A, input).andExpect(status().isOk())), type);
        assertCreationTargets(
                data(call(get(BASE + "/" + id), A, null).andExpect(status().isOk())), type);
    }

    @Test
    void listReturnsAllOwnConfigurations() throws Exception {
        Routine one = fixture(A);
        Routine two = fixture(A);
        fixture(B);
        JsonNode list =
                data(
                        call(get(BASE), A, null)
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.data.page").doesNotExist())
                                .andExpect(jsonPath("$.data.size").doesNotExist())
                                .andExpect(jsonPath("$.data.totalElements").doesNotExist()));
        assertThat(list.path("items").size()).isEqualTo(2);
        assertThat(list.path("items").get(0).path("id").asLong()).isEqualTo(one.getId());
        assertThat(list.path("items").get(1).path("id").asLong()).isEqualTo(two.getId());
        for (JsonNode item : list.path("items")) {
            assertThat(item)
                    .isEqualTo(
                            data(
                                    call(get(BASE + "/" + item.path("id").asLong()), A, null)
                                            .andExpect(status().isOk())));
        }
    }

    @Test
    void listReturnsEmptyItems() throws Exception {
        fixture(B);
        call(get(BASE), A, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items").isArray())
                .andExpect(jsonPath("$.data.items.length()").value(0));
    }

    @Test
    void getReturnsFullRoutineOutsideTransaction() throws Exception {
        Routine saved = fixture(A);
        call(get(BASE + "/" + saved.getId()), A, null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("원본"))
                .andExpect(
                        jsonPath("$.data.exercises[0].routineExerciseId")
                                .value(saved.getExercises().get(0).getId()))
                .andExpect(jsonPath("$.data.exercises[0].exerciseId").value(weightId))
                .andExpect(jsonPath("$.data.exercises[0].recordType").value("WEIGHT_REPS"))
                .andExpect(jsonPath("$.data.exercises[0].weightType").value("EXTERNAL"))
                .andExpect(jsonPath("$.data.exercises[0].targets[0].targetWeightKg").value(40))
                .andExpect(jsonPath("$.data.exercises[0].targets[1].targetReps").value(8))
                .andExpect(jsonPath("$.data.exercises[0].targets[1].setNo").value(2))
                .andExpect(jsonPath("$.data.exercises[1].sortOrder").value(2))
                .andExpect(jsonPath("$.data.exercises[1].targets[0].targetReps").value(15))
                .andExpect(jsonPath("$.data.memberId").doesNotExist())
                .andExpect(jsonPath("$.data.exercises[0].targets[0].id").doesNotExist());
    }

    @Test
    void replaceRetainsIdsAndReplacesWholeConfiguration() throws Exception {
        Routine saved = fixture(A);
        Long retained = saved.getExercises().get(1).getId();
        Long removed = saved.getExercises().get(0).getId();
        JsonNode result =
                data(
                        call(
                                        put(BASE + "/" + saved.getId()),
                                        A,
                                        body(
                                                "수정",
                                                entry(retained, repsId, "15", reps(20)),
                                                entry(null, repsId, "30", reps(25))))
                                .andExpect(status().isOk())
                                .andExpect(header().doesNotExist(HttpHeaders.LOCATION)));
        assertThat(result.path("exercises").get(0).path("routineExerciseId").asLong())
                .isEqualTo(retained);
        assertThat(result.path("exercises").get(1).path("routineExerciseId").asLong())
                .isPositive()
                .isNotEqualTo(retained);
        assertThat(result.path("exercises").get(1).path("sortOrder").asInt()).isEqualTo(2);
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from routine_exercise where id = ?",
                                Long.class,
                                removed))
                .isZero();
        assertThat(queries.get(A, saved.getId()).getName()).isEqualTo("수정");
    }

    @Test
    void copyTargetThroughReplaceIsIndependent() throws Exception {
        Routine saved = fixture(A);
        Long first = saved.getExercises().get(0).getId();
        Long other = saved.getExercises().get(1).getId();
        String path = BASE + "/" + saved.getId();
        call(
                        put(path),
                        A,
                        body(
                                "복사",
                                entry(
                                        first,
                                        weightId,
                                        "90",
                                        weight("40", 12),
                                        weight("60", 8),
                                        weight("60", 8)),
                                entry(other, repsId, "0", reps(15))))
                .andExpect(status().isOk());
        call(
                        put(path),
                        A,
                        body(
                                "복사",
                                entry(
                                        first,
                                        weightId,
                                        "90",
                                        weight("40", 12),
                                        weight("60", 8),
                                        weight("65", 6)),
                                entry(other, repsId, "0", reps(15))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.exercises[0].targets[1].targetWeightKg").value(60))
                .andExpect(jsonPath("$.data.exercises[0].targets[2].targetWeightKg").value(65))
                .andExpect(jsonPath("$.data.exercises[1].targets[0].targetReps").value(15));
    }

    @Test
    void deleteReturnsWrappedNullAndRemovesRoutine() throws Exception {
        Routine saved = fixture(A);
        fixture(B);
        String path = BASE + "/" + saved.getId();
        JsonNode root = json(call(delete(path), A, null).andExpect(status().isOk()));
        assertThat(root.path("success").asBoolean()).isTrue();
        assertThat(root.has("data") && root.path("data").isNull()).isTrue();
        assertThat(root.has("error") && root.path("error").isNull()).isTrue();
        error(call(get(path), A, null), 404, "WORKOUT_ROUTINE_NOT_FOUND");
        error(call(delete(path), A, null), 404, "WORKOUT_ROUTINE_NOT_FOUND");
        call(get(BASE), A, null).andExpect(jsonPath("$.data.items.length()").value(0));
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from routine_exercise where routine_id = ?",
                                Long.class,
                                saved.getId()))
                .isZero();
        for (RoutineExercise item : saved.getExercises()) {
            assertThat(
                            jdbc.queryForObject(
                                    "select count(*) from routine_set_target where routine_exercise_id = ?",
                                    Long.class,
                                    item.getId()))
                    .isZero();
        }
    }

    @Test
    void hidesOtherAndMissingRoutines() throws Exception {
        Routine theirs = fixture(B);
        for (long id : new long[] {theirs.getId(), Long.MAX_VALUE}) {
            for (String method : List.of("GET", "PUT", "DELETE")) {
                error(
                        call(
                                request(
                                        org.springframework.http.HttpMethod.valueOf(method),
                                        BASE + "/" + id),
                                A,
                                method.equals("PUT") ? validBody() : null),
                        404,
                        "WORKOUT_ROUTINE_NOT_FOUND");
            }
        }
        assertThat(queries.get(B, theirs.getId()).getName()).isEqualTo("원본");
        assertThat(queries.get(B, theirs.getId()).getExercises()).hasSize(2);
    }

    @Test
    void requiresAuthenticationForEveryOperation() throws Exception {
        for (String token : List.of("", "Bearer invalid")) {
            for (String operation : List.of("POST", "LIST", "GET", "PUT", "DELETE")) {
                MockHttpServletRequestBuilder req = operation(operation, 1L);
                if (!token.isEmpty()) req.header(HttpHeaders.AUTHORIZATION, token);
                error(mvc.perform(req), 401, "UNAUTHORIZED");
            }
        }
        assertThat(ownRoutineCount()).isZero();
    }

    @Test
    void blocksNotOnboardedMembers() throws Exception {
        given(onboarding.isOnboarded(A)).willReturn(false);
        for (String operation : List.of("POST", "LIST", "GET", "PUT", "DELETE")) {
            error(mvc.perform(auth(operation(operation, 1L), A)), 403, "MEMBER_NOT_ONBOARDED");
        }
        assertThat(ownRoutineCount()).isZero();
    }

    @Test
    void rejectsMalformedStructure() throws Exception {
        Routine saved = fixture(A);
        String[] bodies = {
            "{}",
            "{",
            "null",
            "{\"name\":null,\"exercises\":[]}",
            "{\"name\":\"a\"}",
            "{\"name\":\"a\",\"exercises\":null}",
            "{\"name\":\"a\",\"exercises\":[null]}",
            body("a", "{\"targets\":[]}"),
            body("a", "{\"exerciseId\":" + weightId + "}"),
            body("a", "{\"exerciseId\":" + weightId + ",\"targets\":null}"),
            body("a", entry(null, weightId, "90", "null"))
        };
        for (String input : bodies) {
            error(call(post(BASE), A, input), 400, "INVALID_INPUT");
            error(call(put(BASE + "/" + saved.getId()), A, input), 400, "INVALID_INPUT");
        }
        error(call(get(BASE + "/not-a-number"), A, null), 400, "INVALID_INPUT");
        assertThat(queries.get(A, saved.getId()).getName()).isEqualTo("원본");
        assertThat(ownRoutineCount()).isEqualTo(1);
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(
            strings = {
                "reps",
                "duration",
                "rest",
                "negativeRest",
                "exerciseId",
                "routineExerciseId"
            })
    void rejectsFractionalIntegerFieldsWithoutChangingData(String field) throws Exception {
        Routine saved = fixture(A);
        String path = BASE + "/" + saved.getId();
        JsonNode before = data(call(get(path), A, null).andExpect(status().isOk()));
        String entry =
                switch (field) {
                    case "reps" ->
                            entry(
                                    null,
                                    weightId,
                                    "90",
                                    "{\"targetWeightKg\":40,\"targetReps\":999.9}");
                    case "duration" ->
                            entry(null, durationId, "90", "{\"targetDurationSeconds\":30.9}");
                    case "rest" -> entry(null, weightId, "90.9", weight("40", 8));
                    case "negativeRest" -> entry(null, weightId, "-0.9", weight("40", 8));
                    case "exerciseId" ->
                            entry(null, weightId, "90", weight("40", 8))
                                    .replace(
                                            "\"exerciseId\":" + weightId,
                                            "\"exerciseId\":" + weightId + ".9");
                    case "routineExerciseId" ->
                            entry(
                                            saved.getExercises().getFirst().getId(),
                                            weightId,
                                            "90",
                                            weight("40", 8))
                                    .replace(
                                            "\"routineExerciseId\":"
                                                    + saved.getExercises().getFirst().getId(),
                                            "\"routineExerciseId\":"
                                                    + saved.getExercises().getFirst().getId()
                                                    + ".9");
                    default -> throw new AssertionError(field);
                };
        for (MockHttpServletRequestBuilder request : List.of(post(BASE), put(path))) {
            error(call(request, A, body("저장되면 안 됨", entry)), 400, "INVALID_INPUT");
            assertThat(ownRoutineCount()).isEqualTo(1);
            assertThat(data(call(get(path), A, null).andExpect(status().isOk()))).isEqualTo(before);
        }
    }

    @Test
    void rejectsInvalidRoutineValues() throws Exception {
        Routine saved = fixture(A);
        List<String> inputs = new java.util.ArrayList<>();
        inputs.add(body(" ", entry(null, weightId, "90", weight("40", 8))));
        inputs.add(body("가".repeat(51), entry(null, weightId, "90", weight("40", 8))));
        inputs.add(body("a"));
        inputs.add(body("a", entry(null, weightId, "90")));
        for (String kg : List.of("-0.01", "1000.01", "0.001"))
            inputs.add(body("a", entry(null, weightId, "90", weight(kg, 8))));
        for (int count : new int[] {0, 1000})
            inputs.add(body("a", entry(null, repsId, "90", reps(count))));
        for (int time : new int[] {0, 86401})
            inputs.add(body("a", entry(null, durationId, "90", duration(time))));
        for (String rest : List.of("-1", "3601"))
            inputs.add(body("a", entry(null, weightId, rest, weight("40", 8))));
        inputs.add(body("a", entry(null, weightId, "90", reps(8))));
        inputs.add(body("a", entry(null, weightId, "90", "{\"targetWeightKg\":40}")));
        inputs.add(
                body(
                        "a",
                        entry(
                                null,
                                weightId,
                                "90",
                                "{\"targetWeightKg\":40,\"targetReps\":8,\"targetDurationSeconds\":30}")));
        inputs.add(body("a", entry(null, repsId, "90", weight("40", 8))));
        inputs.add(body("a", entry(null, durationId, "90", reps(8))));
        for (String input : inputs) {
            error(call(post(BASE), A, input), 400, "WORKOUT_ROUTINE_INVALID");
            error(call(put(BASE + "/" + saved.getId()), A, input), 400, "WORKOUT_ROUTINE_INVALID");
        }
        assertThat(queries.get(A, saved.getId()).getName()).isEqualTo("원본");
        assertThat(
                        queries.get(A, saved.getId())
                                .getExercises()
                                .getFirst()
                                .getTargets()
                                .getFirst()
                                .getGoal()
                                .getTargetWeightKg())
                .isEqualByComparingTo("40");
        assertThat(ownRoutineCount()).isEqualTo(1);
    }

    @Test
    void acceptsBoundaryValuesAndDefaultRest() throws Exception {
        String name = "가".repeat(50);
        String input =
                body(
                        name,
                        entry(
                                null,
                                weightId,
                                "0",
                                weight("0", 1),
                                weight("1000", 999),
                                weight("1.2300", 8)),
                        entry(null, repsId, "3600", reps(1), reps(999)),
                        entry(null, durationId, "null", duration(1), duration(86400)));
        for (int i = 0; i < 2; i++) {
            JsonNode created = data(call(post(BASE), A, input).andExpect(status().isCreated()));
            assertBoundaryTargets(
                    data(
                            call(get(BASE + "/" + created.path("id").asLong()), A, null)
                                    .andExpect(status().isOk())));
            JsonNode replaced =
                    data(
                            call(put(BASE + "/" + created.path("id").asLong()), A, input)
                                    .andExpect(status().isOk()));
            assertBoundaryTargets(created);
            assertBoundaryTargets(replaced);
            assertBoundaryTargets(
                    data(
                            call(get(BASE + "/" + created.path("id").asLong()), A, null)
                                    .andExpect(status().isOk())));
            assertThat(replaced.path("name").asText()).isEqualTo(name);
            assertThat(replaced.path("exercises").get(2).path("restSeconds").asInt()).isEqualTo(90);
            JsonNode target = replaced.path("exercises").get(2).path("targets").get(1);
            assertThat(target.path("targetDurationSeconds").asInt()).isEqualTo(86400);
            assertThat(target.has("targetWeightKg") && target.path("targetWeightKg").isNull())
                    .isTrue();
            assertThat(target.has("targetReps") && target.path("targetReps").isNull()).isTrue();
        }
        String omittedRest =
                body("기본", "{\"exerciseId\":" + repsId + ",\"targets\":[" + reps(8) + "]}");
        call(post(BASE), A, omittedRest)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.exercises[0].restSeconds").value(90));
        assertThat(ownRoutineCount()).isEqualTo(3);
    }

    @Test
    void rejectsInvalidChildReferences() throws Exception {
        Routine own = fixture(A);
        Routine other = fixture(B);
        Long item = own.getExercises().get(0).getId();
        String validExisting = entry(item, weightId, "90", weight("40", 8));
        error(call(post(BASE), A, body("잘못된 생성", validExisting)), 400, "WORKOUT_ROUTINE_INVALID");
        for (String input :
                List.of(
                        body(
                                "a",
                                entry(
                                        other.getExercises().get(0).getId(),
                                        weightId,
                                        "90",
                                        weight("40", 8))),
                        body("a", validExisting, validExisting),
                        body("a", entry(item, repsId, "90", reps(8))))) {
            error(call(put(BASE + "/" + own.getId()), A, input), 400, "WORKOUT_ROUTINE_INVALID");
        }
        assertThat(queries.get(A, own.getId()).getName()).isEqualTo("원본");
        assertThat(queries.get(B, other.getId()).getName()).isEqualTo("원본");
    }

    @Test
    void retainsDiscontinuedItemsButRejectsNewSelection() throws Exception {
        Routine saved = fixture(A);
        jdbc.update(
                "update exercise set is_active = false, record_type = 'DURATION', weight_type = 'NONE' where id = ?",
                weightId);
        call(
                        put(BASE + "/" + saved.getId()),
                        A,
                        body(
                                "유지",
                                entry(saved.getExercises().get(1).getId(), repsId, "0", reps(15)),
                                entry(
                                        saved.getExercises().get(0).getId(),
                                        weightId,
                                        "60",
                                        weight("65", 6))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.exercises[1].recordType").value("WEIGHT_REPS"))
                .andExpect(jsonPath("$.data.exercises[1].weightType").value("EXTERNAL"));
        for (long id : new long[] {weightId, Long.MAX_VALUE}) {
            error(
                    call(post(BASE), A, body("새 선택", entry(null, id, "90", weight("40", 8)))),
                    400,
                    "WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE");
            error(
                    call(
                            put(BASE + "/" + saved.getId()),
                            A,
                            body("새 선택", entry(null, id, "90", weight("40", 8)))),
                    400,
                    "WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE");
        }
        jdbc.update(
                "update exercise set record_type = null, weight_type = null where id = ?",
                durationId);
        error(
                call(post(BASE), A, body("미설정", entry(null, durationId, "90", duration(30)))),
                400,
                "WORKOUT_ROUTINE_EXERCISE_UNAVAILABLE");
        assertThat(queries.get(A, saved.getId()).getName()).isEqualTo("유지");
    }

    @Test
    void apiDocsDescribeAllRoutineOperations() throws Exception {
        JsonNode root = json(mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()));
        JsonNode collection = root.path("paths").path(BASE);
        JsonNode resource = root.path("paths").path(BASE + "/{routineId}");
        String[][] operations = {
            {"post", "createRoutine", "201"},
            {"get", "listRoutines", "200"},
            {"get", "getRoutine", "200"},
            {"put", "replaceRoutine", "200"},
            {"delete", "deleteRoutine", "200"}
        };
        for (int i = 0; i < operations.length; i++) {
            JsonNode op = (i < 2 ? collection : resource).path(operations[i][0]);
            assertThat(op.path("operationId").asText()).isEqualTo(operations[i][1]);
            assertThat(
                            op.path("responses")
                                    .path(operations[i][2])
                                    .path("content")
                                    .has("application/json"))
                    .isTrue();
            for (String code :
                    i < 2 ? List.of("401", "403") : List.of("400", "401", "403", "404")) {
                assertThat(op.path("responses").path(code).path("content").has("application/json"))
                        .isTrue();
                JsonNode errorSchema =
                        op.path("responses")
                                .path(code)
                                .path("content")
                                .path("application/json")
                                .path("schema");
                assertThat(errorSchema.path("$ref").asText())
                        .isEqualTo("#/components/schemas/ApiResponseVoid");
                assertThat(resolve(root, errorSchema).path("properties").has("error")).isTrue();
            }
            for (JsonNode param : op.path("parameters"))
                assertThat(param.path("name").asText()).isEqualTo("routineId");
        }
        assertThat(collection.path("get").path("description").asText()).contains("페이징", "전체 사본");
        assertThat(collection.path("post").path("description").asText()).contains("자동 재시도");
        JsonNode response = root.path("components").path("schemas").path("RoutineResponse");
        assertThat(strings(response.path("required"))).contains("id", "name", "exercises");
        assertThat(response.path("properties").has("memberId")).isFalse();
        JsonNode exercise =
                resolve(root, response.path("properties").path("exercises").path("items"));
        assertThat(strings(exercise.path("required")))
                .contains(
                        "routineExerciseId",
                        "exerciseId",
                        "sortOrder",
                        "restSeconds",
                        "recordType",
                        "weightType",
                        "targets");
        assertThat(
                        strings(
                                resolve(root, exercise.path("properties").path("recordType"))
                                        .path("enum")))
                .containsExactlyInAnyOrder("WEIGHT_REPS", "REPS", "DURATION");
        assertThat(
                        strings(
                                resolve(root, exercise.path("properties").path("weightType"))
                                        .path("enum")))
                .containsExactlyInAnyOrder("EXTERNAL", "ADDITIONAL", "ASSISTANCE", "NONE");
        JsonNode target = resolve(root, exercise.path("properties").path("targets").path("items"));
        assertThat(target.path("properties").has("id")).isFalse();
        assertThat(strings(target.path("required")))
                .contains("setNo", "targetWeightKg", "targetReps", "targetDurationSeconds");
        for (String field : List.of("targetWeightKg", "targetReps", "targetDurationSeconds"))
            assertThat(strings(target.path("properties").path(field).path("type")))
                    .contains("null");
        JsonNode request = root.path("components").path("schemas").path("RoutineSaveRequest");
        assertThat(strings(request.path("required"))).contains("name", "exercises");
        assertThat(request.path("properties").has("memberId")).isFalse();
        assertNestedRequestSchemas(root);
    }

    @Test
    void storedContractDescribesNestedRequestNullability() throws Exception {
        JsonNode contract =
                JsonMapper.builder()
                        .build()
                        .readTree(Files.readString(Path.of("../contracts/openapi.json")));
        assertNestedRequestSchemas(contract);
    }

    private static void assertNestedRequestSchemas(JsonNode root) {
        JsonNode schemas = root.path("components").path("schemas");
        JsonNode exercise = schemas.path("RoutineExerciseRequest");
        assertThat(strings(exercise.path("required")))
                .containsExactlyInAnyOrder("exerciseId", "targets");
        for (String field : List.of("routineExerciseId", "restSeconds")) {
            assertThat(strings(exercise.path("required"))).doesNotContain(field);
            assertThat(strings(exercise.path("properties").path(field).path("type")))
                    .contains("null");
        }
        JsonNode target = schemas.path("RoutineTargetRequest");
        for (String field : List.of("targetWeightKg", "targetReps", "targetDurationSeconds")) {
            assertThat(strings(target.path("required"))).doesNotContain(field);
            assertThat(strings(target.path("properties").path(field).path("type")))
                    .contains("null");
        }
    }

    private static void assertCreationTargets(JsonNode routine, ExerciseRecordType type) {
        JsonNode first = routine.path("exercises").get(0).path("targets");
        JsonNode second = routine.path("exercises").get(1).path("targets");
        assertThat(first.size()).isEqualTo(2);
        assertThat(second.size()).isEqualTo(1);
        switch (type) {
            case WEIGHT_REPS -> {
                assertThat(first.get(0).path("targetWeightKg").asDouble()).isEqualTo(40);
                assertThat(first.get(1).path("targetWeightKg").asDouble()).isEqualTo(40);
                assertThat(second.get(0).path("targetWeightKg").asDouble()).isEqualTo(40);
                assertThat(first.get(0).path("targetReps").asInt()).isEqualTo(12);
                assertThat(first.get(1).path("targetReps").asInt()).isEqualTo(8);
                assertThat(second.get(0).path("targetReps").asInt()).isEqualTo(8);
            }
            case REPS -> {
                assertThat(first.get(0).path("targetReps").asInt()).isEqualTo(12);
                assertThat(first.get(1).path("targetReps").asInt()).isEqualTo(8);
                assertThat(second.get(0).path("targetReps").asInt()).isEqualTo(8);
            }
            case DURATION -> {
                assertThat(first.get(0).path("targetDurationSeconds").asInt()).isEqualTo(12);
                assertThat(first.get(1).path("targetDurationSeconds").asInt()).isEqualTo(8);
                assertThat(second.get(0).path("targetDurationSeconds").asInt()).isEqualTo(8);
            }
        }
    }

    private static void assertBoundaryTargets(JsonNode routine) {
        JsonNode exercises = routine.path("exercises");
        assertThat(exercises.size()).isEqualTo(3);
        JsonNode weights = exercises.get(0).path("targets");
        assertThat(weights.size()).isEqualTo(3);
        assertThat(weights.get(0).path("targetWeightKg").asDouble()).isEqualTo(0);
        assertThat(weights.get(1).path("targetWeightKg").asDouble()).isEqualTo(1000);
        assertThat(weights.get(2).path("targetWeightKg").asDouble()).isEqualTo(1.23);
        assertThat(weights.get(0).path("targetReps").asInt()).isEqualTo(1);
        assertThat(weights.get(1).path("targetReps").asInt()).isEqualTo(999);
        assertThat(weights.get(2).path("targetReps").asInt()).isEqualTo(8);
        JsonNode reps = exercises.get(1).path("targets");
        assertThat(reps.size()).isEqualTo(2);
        assertThat(reps.get(0).path("targetReps").asInt()).isEqualTo(1);
        assertThat(reps.get(1).path("targetReps").asInt()).isEqualTo(999);
        JsonNode durations = exercises.get(2).path("targets");
        assertThat(durations.size()).isEqualTo(2);
        assertThat(durations.get(0).path("targetDurationSeconds").asInt()).isEqualTo(1);
        assertThat(durations.get(1).path("targetDurationSeconds").asInt()).isEqualTo(86400);
        assertThat(exercises.get(0).path("restSeconds").asInt()).isEqualTo(0);
        assertThat(exercises.get(1).path("restSeconds").asInt()).isEqualTo(3600);
        assertThat(exercises.get(2).path("restSeconds").asInt()).isEqualTo(90);
    }

    private long exercise(String source, ExerciseRecordType type, ExerciseWeightType weight) {
        return catalog.saveAndFlush(
                        new Exercise(
                                source,
                                source,
                                source,
                                BodyPart.CHEST,
                                Equipment.BARBELL,
                                true,
                                new ExerciseRecordingPolicy(type, weight)))
                .getId();
    }

    private Routine fixture(long owner) {
        return service.create(
                owner,
                new RoutineCommand(
                        "원본",
                        List.of(
                                new Routine.ExerciseInput(
                                        null,
                                        weightId,
                                        90,
                                        List.of(
                                                new Routine.GoalInput(
                                                        new BigDecimal("40"), 12, null),
                                                new Routine.GoalInput(
                                                        new BigDecimal("60"), 8, null))),
                                new Routine.ExerciseInput(
                                        null,
                                        repsId,
                                        0,
                                        List.of(new Routine.GoalInput(null, 15, null))))));
    }

    private long ownRoutineCount() {
        return jdbc.queryForObject(
                "select count(*) from routine where member_id = ?", Long.class, A);
    }

    private long idFor(ExerciseRecordType type) {
        return switch (type) {
            case WEIGHT_REPS -> weightId;
            case REPS -> repsId;
            case DURATION -> durationId;
        };
    }

    private static String goalFor(ExerciseRecordType type, int value) {
        return switch (type) {
            case WEIGHT_REPS -> weight("40", value);
            case REPS -> reps(value);
            case DURATION -> duration(value);
        };
    }

    private String validBody() {
        return body("입력", entry(null, weightId, "90", weight("40", 8)));
    }

    private static String body(String name, String... entries) {
        return "{\"name\":\"" + name + "\",\"exercises\":[" + String.join(",", entries) + "]}";
    }

    private static String entry(Long child, long exercise, String rest, String... targets) {
        return "{\"routineExerciseId\":"
                + child
                + ",\"exerciseId\":"
                + exercise
                + ",\"restSeconds\":"
                + rest
                + ",\"targets\":["
                + String.join(",", targets)
                + "]}";
    }

    private static String weight(String kg, int reps) {
        return "{\"targetWeightKg\":" + kg + ",\"targetReps\":" + reps + "}";
    }

    private static String reps(int count) {
        return "{\"targetReps\":" + count + "}";
    }

    private static String duration(int seconds) {
        return "{\"targetDurationSeconds\":" + seconds + "}";
    }

    private MockHttpServletRequestBuilder operation(String operation, long id) {
        return switch (operation) {
            case "POST" -> post(BASE).contentType(MediaType.APPLICATION_JSON).content(validBody());
            case "PUT" ->
                    put(BASE + "/" + id)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(validBody());
            case "DELETE" -> delete(BASE + "/" + id);
            case "GET" -> get(BASE + "/" + id);
            default -> get(BASE);
        };
    }

    private MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder request, long member) {
        return request.header(
                HttpHeaders.AUTHORIZATION,
                "Bearer "
                        + tokens.createAccessToken(
                                new AuthenticatedMember(member, MemberRole.USER),
                                UUID.randomUUID().toString()));
    }

    private ResultActions call(MockHttpServletRequestBuilder request, long member, String body)
            throws Exception {
        if (body != null) request.contentType(MediaType.APPLICATION_JSON).content(body);
        return mvc.perform(auth(request, member));
    }

    private static void error(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.data").value((Object) null))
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
}

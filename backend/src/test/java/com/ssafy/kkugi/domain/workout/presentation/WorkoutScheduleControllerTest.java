package com.ssafy.kkugi.domain.workout.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.domain.workout.application.RoutineCommand;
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
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.stream.StreamSupport;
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

/** 실제 서비스 트랜잭션이 종료된 뒤 HTTP 응답을 검증한다. 플랜 T1-T17. */
@SpringBootTest
@AutoConfigureMockMvc
class WorkoutScheduleControllerTest {
    private static final long A = 97001L;
    private static final long B = 97002L;
    private static final String BASE = "/api/v1/workout-schedules";
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    @Autowired MockMvc mvc;
    @Autowired RoutineService routineService;
    @Autowired RoutineRepository routineRepository;
    @Autowired WorkoutScheduleRepository scheduleRepository;
    @Autowired ExerciseRepository catalog;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager transactions;
    @Autowired JwtTokenService tokens;
    @MockitoBean MemberOnboardingStatus onboarding;
    private TransactionTemplate tx;
    private LocalDate today;
    private long routineA;
    private long routineB;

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
        tx = new TransactionTemplate(transactions);
        today = LocalDate.now(SEOUL);
        long exerciseId =
                catalog.saveAndFlush(
                                new Exercise(
                                        "s97",
                                        "s97",
                                        "s97",
                                        BodyPart.CHEST,
                                        Equipment.BARBELL,
                                        true,
                                        new ExerciseRecordingPolicy(
                                                ExerciseRecordType.WEIGHT_REPS,
                                                ExerciseWeightType.EXTERNAL)))
                        .getId();
        routineA = routine(A, exerciseId);
        routineB = routine(B, exerciseId);
    }

    @AfterEach
    void cleanup() {
        tx.executeWithoutResult(
                status -> {
                    jdbc.update("delete from routine_schedule where member_id in (?, ?)", A, B);
                    jdbc.update(
                            "delete from routine_set_target where routine_exercise_id in (select id from routine_exercise where routine_id in (select id from routine where member_id in (?, ?)))",
                            A,
                            B);
                    jdbc.update(
                            "delete from routine_exercise where routine_id in (select id from routine where member_id in (?, ?))",
                            A,
                            B);
                    jdbc.update("delete from routine where member_id in (?, ?)", A, B);
                    jdbc.update("delete from exercise where source_id = 's97'");
                });
    }

    @Test
    void createReturnsCreatedSchedule() throws Exception {
        for (LocalDate date : List.of(today, today.plusDays(1))) {
            ResultActions created =
                    call(post(BASE), A, createBody(routineA, date.toString()))
                            .andExpect(status().isCreated())
                            .andExpect(jsonPath("$.success").value(true))
                            .andExpect(jsonPath("$.error").value((Object) null));
            JsonNode result = data(created);
            long id = result.path("id").asLong();
            assertThat(id).isPositive();
            created.andExpect(header().string(HttpHeaders.LOCATION, BASE + "/" + id));
            assertThat(result.path("routineId").asLong()).isEqualTo(routineA);
            assertThat(result.path("scheduledDate").asText()).isEqualTo(date.toString());
            assertThat(
                            result.has("completedSessionId")
                                    && result.path("completedSessionId").isNull())
                    .isTrue();
            assertThat(result.has("memberId")).isFalse();
            WorkoutSchedule saved = scheduleRepository.findById(id).orElseThrow();
            assertThat(saved.getMemberId()).isEqualTo(A);
            assertThat(saved.getScheduledDate()).isEqualTo(date);
        }
    }

    @Test
    void rejectsPastDateOnCreate() throws Exception {
        error(
                call(post(BASE), A, createBody(routineA, today.minusDays(1).toString())),
                400,
                "WORKOUT_SCHEDULE_INVALID");
        assertThat(ownCount()).isZero();
    }

    @Test
    void rejectsMalformedCreateBody() throws Exception {
        for (String body :
                List.of(
                        "{\"scheduledDate\":\"" + today + "\"}",
                        "{\"routineId\":" + routineA + "}",
                        "{\"routineId\":" + routineA + ",\"scheduledDate\":\"2026-13-01\"}",
                        "{\"routineId\":" + routineA + ",\"scheduledDate\":null}",
                        "")) {
            error(call(post(BASE), A, body), 400, "INVALID_INPUT");
        }
        error(call(patch(BASE + "/abc"), A, moveBody(today.toString())), 400, "INVALID_INPUT");
        error(call(delete(BASE + "/abc"), A, null), 400, "INVALID_INPUT");
        assertThat(ownCount()).isZero();
    }

    @Test
    void hidesOtherOrMissingRoutineOnCreate() throws Exception {
        for (long routineId : new long[] {routineB, Long.MAX_VALUE}) {
            error(
                    call(post(BASE), A, createBody(routineId, today.toString())),
                    404,
                    "WORKOUT_ROUTINE_NOT_FOUND");
        }
        assertThat(ownCount()).isZero();
    }

    @Test
    void listReturnsRangeInclusiveInOrder() throws Exception {
        LocalDate from = today;
        long second22 = schedule(A, routineA, from.plusDays(2));
        long first22 = schedule(A, routineA, from.plusDays(2));
        long d20 = schedule(A, routineA, from);
        long d26 = schedule(A, routineA, from.plusDays(6));
        schedule(A, routineA, from.minusDays(1));
        schedule(A, routineA, from.plusDays(7));
        schedule(B, routineB, from.plusDays(2));
        JsonNode items =
                data(call(
                                        get(BASE)
                                                .param("from", from.toString())
                                                .param("to", from.plusDays(6).toString()),
                                        A,
                                        null)
                                .andExpect(status().isOk()))
                        .path("items");
        assertThat(items.size()).isEqualTo(4);
        assertThat(ids(items)).containsExactly(d20, second22, first22, d26);
        assertThat(items.get(1).path("id").asLong()).isLessThan(items.get(2).path("id").asLong());
        for (JsonNode item : items) {
            assertThat(item.path("routineId").asLong()).isEqualTo(routineA);
            assertThat(item.path("scheduledDate").asText()).isNotEmpty();
            assertThat(item.has("completedSessionId") && item.path("completedSessionId").isNull())
                    .isTrue();
            assertThat(item.has("memberId")).isFalse();
        }
    }

    @Test
    void listIncludesPastCompletedAndDetachedSchedules() throws Exception {
        long past = schedule(A, routineA, today.minusDays(10));
        long completed = schedule(A, routineA, today.minusDays(5));
        complete(completed, 970001L);
        long detached = schedule(A, routineA, today.minusDays(3));
        complete(detached, 970002L);
        jdbc.update("update routine_schedule set routine_id = null where id = ?", detached);
        JsonNode items =
                data(call(
                                        get(BASE)
                                                .param("from", today.minusDays(10).toString())
                                                .param("to", today.toString()),
                                        A,
                                        null)
                                .andExpect(status().isOk()))
                        .path("items");
        assertThat(ids(items)).containsExactly(past, completed, detached);
        assertThat(items.get(0).path("completedSessionId").isNull()).isTrue();
        assertThat(items.get(1).path("completedSessionId").asLong()).isEqualTo(970001L);
        assertThat(items.get(1).path("routineId").asLong()).isEqualTo(routineA);
        assertThat(items.get(2).path("completedSessionId").asLong()).isEqualTo(970002L);
        assertThat(items.get(2).has("routineId") && items.get(2).path("routineId").isNull())
                .isTrue();
    }

    @Test
    void listReturnsEmptyItems() throws Exception {
        schedule(A, routineA, today.plusDays(30));
        call(
                        get(BASE)
                                .param("from", today.toString())
                                .param("to", today.plusDays(7).toString()),
                        A,
                        null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(0));
    }

    @Test
    void rejectsInvalidRange() throws Exception {
        error(call(get(BASE).param("to", "2026-10-26"), A, null), 400, "INVALID_INPUT");
        error(call(get(BASE).param("from", "2026-10-20"), A, null), 400, "INVALID_INPUT");
        error(
                call(get(BASE).param("from", "2026-10-99").param("to", "2026-10-26"), A, null),
                400,
                "INVALID_INPUT");
        error(
                call(get(BASE).param("from", "2026-10-26").param("to", "2026-10-20"), A, null),
                400,
                "INVALID_INPUT");
        error(
                call(get(BASE).param("from", "2026-01-01").param("to", "2027-01-02"), A, null),
                400,
                "WORKOUT_SCHEDULE_INVALID");
        call(get(BASE).param("from", "2026-01-01").param("to", "2027-01-01"), A, null)
                .andExpect(status().isOk());
    }

    @Test
    void moveAllowsPastDateForUncompleted() throws Exception {
        long id = schedule(A, routineA, today.plusDays(1));
        LocalDate target = today.minusDays(3);
        JsonNode result =
                data(
                        call(patch(BASE + "/" + id), A, moveBody(target.toString()))
                                .andExpect(status().isOk())
                                .andExpect(header().doesNotExist(HttpHeaders.LOCATION)));
        assertThat(result.path("id").asLong()).isEqualTo(id);
        assertThat(result.path("scheduledDate").asText()).isEqualTo(target.toString());
        assertThat(scheduleRepository.findById(id).orElseThrow().getScheduledDate())
                .isEqualTo(target);
        error(call(patch(BASE + "/" + id), A, "{}"), 400, "INVALID_INPUT");
        error(
                call(patch(BASE + "/" + id), A, moveBody("0999-01-01")),
                400,
                "WORKOUT_SCHEDULE_INVALID");
    }

    @Test
    void rejectsMoveOfCompletedSchedule() throws Exception {
        long id = schedule(A, routineA, today);
        complete(id, 970003L);
        error(
                call(patch(BASE + "/" + id), A, moveBody(today.plusDays(1).toString())),
                409,
                "WORKOUT_SCHEDULE_ALREADY_COMPLETED");
        assertThat(scheduleRepository.findById(id).orElseThrow().getScheduledDate())
                .isEqualTo(today);
    }

    @Test
    void deleteReturnsWrappedNullAndRemovesSchedule() throws Exception {
        long past = schedule(A, routineA, today.minusDays(2));
        long future = schedule(A, routineA, today.plusDays(2));
        for (long id : new long[] {past, future}) {
            JsonNode root = json(call(delete(BASE + "/" + id), A, null).andExpect(status().isOk()));
            assertThat(root.path("success").asBoolean()).isTrue();
            assertThat(root.has("data") && root.path("data").isNull()).isTrue();
            assertThat(root.has("error") && root.path("error").isNull()).isTrue();
            assertThat(scheduleRepository.findById(id)).isEmpty();
            error(call(delete(BASE + "/" + id), A, null), 404, "WORKOUT_SCHEDULE_NOT_FOUND");
        }
        call(
                        get(BASE)
                                .param("from", today.minusDays(2).toString())
                                .param("to", today.plusDays(2).toString()),
                        A,
                        null)
                .andExpect(jsonPath("$.data.items.length()").value(0));
        assertThat(routineRepository.findById(routineA)).isPresent();
    }

    @Test
    void rejectsDeleteOfCompletedSchedule() throws Exception {
        long id = schedule(A, routineA, today);
        complete(id, 970004L);
        error(call(delete(BASE + "/" + id), A, null), 409, "WORKOUT_SCHEDULE_ALREADY_COMPLETED");
        WorkoutSchedule kept = scheduleRepository.findById(id).orElseThrow();
        assertThat(kept.getCompletedSessionId()).isEqualTo(970004L);
    }

    @Test
    void hidesOtherAndMissingSchedules() throws Exception {
        long theirs = schedule(B, routineB, today);
        for (long id : new long[] {theirs, Long.MAX_VALUE}) {
            error(
                    call(patch(BASE + "/" + id), A, moveBody(today.plusDays(1).toString())),
                    404,
                    "WORKOUT_SCHEDULE_NOT_FOUND");
            error(call(delete(BASE + "/" + id), A, null), 404, "WORKOUT_SCHEDULE_NOT_FOUND");
        }
        WorkoutSchedule kept = scheduleRepository.findById(theirs).orElseThrow();
        assertThat(kept.getScheduledDate()).isEqualTo(today);
    }

    @Test
    void requiresAuthenticationForEveryOperation() throws Exception {
        for (String token : List.of("", "Bearer invalid")) {
            for (String operation : List.of("POST", "LIST", "PATCH", "DELETE")) {
                MockHttpServletRequestBuilder req = operation(operation, 1L);
                if (!token.isEmpty()) req.header(HttpHeaders.AUTHORIZATION, token);
                error(mvc.perform(req), 401, "UNAUTHORIZED");
            }
        }
        assertThat(ownCount()).isZero();
    }

    @Test
    void blocksNotOnboardedMembers() throws Exception {
        given(onboarding.isOnboarded(A)).willReturn(false);
        for (String operation : List.of("POST", "LIST", "PATCH", "DELETE")) {
            error(mvc.perform(auth(operation(operation, 1L), A)), 403, "MEMBER_NOT_ONBOARDED");
        }
        assertThat(ownCount()).isZero();
    }

    @Test
    void apiDocsDescribeAllScheduleOperations() throws Exception {
        JsonNode root = json(mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()));
        assertScheduleOperations(root);
        JsonNode collection = root.path("paths").path(BASE);
        JsonNode resource = root.path("paths").path(BASE + "/{scheduleId}");
        String[][] operations = {
            {"post", "createWorkoutSchedule", "201", "400,401,403,404"},
            {"get", "listWorkoutSchedules", "200", "400,401,403"},
            {"patch", "moveWorkoutSchedule", "200", "400,401,403,404,409"},
            {"delete", "deleteWorkoutSchedule", "200", "400,401,403,404,409"}
        };
        for (int i = 0; i < operations.length; i++) {
            JsonNode op = (i < 2 ? collection : resource).path(operations[i][0]);
            assertThat(
                            op.path("responses")
                                    .path(operations[i][2])
                                    .path("content")
                                    .has("application/json"))
                    .isTrue();
            for (String code : operations[i][3].split(",")) {
                JsonNode errorSchema =
                        op.path("responses")
                                .path(code)
                                .path("content")
                                .path("application/json")
                                .path("schema");
                assertThat(errorSchema.path("$ref").asText())
                        .as(operations[i][1] + " " + code)
                        .isEqualTo("#/components/schemas/ApiResponseVoid");
                assertThat(resolve(root, errorSchema).path("properties").has("error")).isTrue();
            }
            List<String> params =
                    StreamSupport.stream(op.path("parameters").spliterator(), false)
                            .map(p -> p.path("name").asText())
                            .toList();
            if (i == 1) assertThat(params).containsExactlyInAnyOrder("from", "to");
            else if (i >= 2) assertThat(params).containsExactly("scheduleId");
            else assertThat(params).isEmpty();
        }
        assertThat(collection.path("get").path("description").asText()).contains("페이징", "366");
        assertThat(collection.path("post").path("description").asText()).contains("자동 재시도");
        JsonNode response = root.path("components").path("schemas").path("WorkoutScheduleResponse");
        assertThat(strings(response.path("required")))
                .containsExactlyInAnyOrder(
                        "id", "routineId", "scheduledDate", "completedSessionId");
        assertThat(response.path("properties").has("memberId")).isFalse();
        for (String field : List.of("routineId", "completedSessionId"))
            assertThat(strings(response.path("properties").path(field).path("type")))
                    .contains("null");
        assertThat(strings(response.path("properties").path("id").path("type")))
                .doesNotContain("null");
        assertThat(response.path("properties").path("scheduledDate").path("format").asText())
                .isEqualTo("date");
        JsonNode create =
                root.path("components").path("schemas").path("WorkoutScheduleCreateRequest");
        assertThat(strings(create.path("required")))
                .containsExactlyInAnyOrder("routineId", "scheduledDate");
        assertThat(create.path("properties").has("memberId")).isFalse();
        JsonNode move = root.path("components").path("schemas").path("WorkoutScheduleMoveRequest");
        assertThat(strings(move.path("required"))).containsExactly("scheduledDate");
        JsonNode list = root.path("components").path("schemas").path("WorkoutScheduleListResponse");
        assertThat(strings(list.path("required"))).containsExactly("items");
    }

    @Test
    void storedContractDescribesScheduleOperations() throws Exception {
        JsonNode contract =
                JsonMapper.builder()
                        .build()
                        .readTree(Files.readString(Path.of("../contracts/openapi.json")));
        assertScheduleOperations(contract);
    }

    private static void assertScheduleOperations(JsonNode root) {
        JsonNode collection = root.path("paths").path(BASE);
        JsonNode resource = root.path("paths").path(BASE + "/{scheduleId}");
        assertThat(collection.path("post").path("operationId").asText())
                .isEqualTo("createWorkoutSchedule");
        assertThat(collection.path("get").path("operationId").asText())
                .isEqualTo("listWorkoutSchedules");
        assertThat(resource.path("patch").path("operationId").asText())
                .isEqualTo("moveWorkoutSchedule");
        assertThat(resource.path("delete").path("operationId").asText())
                .isEqualTo("deleteWorkoutSchedule");
        assertThat(resource.has("get")).isFalse();
    }

    private long routine(long owner, long exerciseId) {
        return routineService
                .create(
                        owner,
                        new RoutineCommand(
                                "일정용",
                                List.of(
                                        new Routine.ExerciseInput(
                                                null,
                                                exerciseId,
                                                90,
                                                List.of(
                                                        new Routine.GoalInput(
                                                                new BigDecimal("40"), 8, null))))))
                .getId();
    }

    /** 과거 날짜도 만들 수 있도록 예정일을 "오늘"로 넘겨 루트 규칙을 통과시킨 뒤 저장한다. */
    private long schedule(long owner, long routineId, LocalDate date) {
        return scheduleRepository
                .save(WorkoutSchedule.create(owner, routineId, date, date))
                .getId();
    }

    /** H2는 entity로 스키마를 만들어 세션 FK가 없으므로 완료 연결만 직접 기록한다. */
    private void complete(long scheduleId, long sessionId) {
        jdbc.update(
                "update routine_schedule set completed_session_id = ? where id = ?",
                sessionId,
                scheduleId);
    }

    private long ownCount() {
        return jdbc.queryForObject(
                "select count(*) from routine_schedule where member_id = ?", Long.class, A);
    }

    private static String createBody(long routineId, String date) {
        return "{\"routineId\":" + routineId + ",\"scheduledDate\":\"" + date + "\"}";
    }

    private static String moveBody(String date) {
        return "{\"scheduledDate\":\"" + date + "\"}";
    }

    private MockHttpServletRequestBuilder operation(String operation, long id) {
        return switch (operation) {
            case "POST" ->
                    post(BASE)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(createBody(routineA, today.toString()));
            case "PATCH" ->
                    patch(BASE + "/" + id)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(moveBody(today.toString()));
            case "DELETE" -> delete(BASE + "/" + id);
            default -> get(BASE).param("from", today.toString()).param("to", today.toString());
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

    private static List<Long> ids(JsonNode items) {
        return StreamSupport.stream(items.spliterator(), false)
                .map(item -> item.path("id").asLong())
                .toList();
    }

    private static JsonNode resolve(JsonNode root, JsonNode node) {
        return node.has("$ref") ? root.at(node.path("$ref").asText().substring(1)) : node;
    }

    private static List<String> strings(JsonNode array) {
        return StreamSupport.stream(array.spliterator(), false).map(JsonNode::asText).toList();
    }
}

package com.ssafy.kkugi.domain.workout.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.ssafy.kkugi.domain.growth.application.FirstRecordBadgeAwarder;
import com.ssafy.kkugi.domain.growth.application.FirstRecordBadgeQuery;
import com.ssafy.kkugi.domain.growth.application.GrowthBadge;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.domain.workout.WorkoutRecordFixtures;
import com.ssafy.kkugi.domain.workout.application.WorkoutSessionService;
import com.ssafy.kkugi.domain.workout.application.WorkoutSessionStoreResult;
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
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** 실제 저장 트랜잭션을 거친 업로드 응답을 검증한다. 플랜 T1-T17과 플랜 S15P31E101-589 T8-T10. */
@SpringBootTest
@AutoConfigureMockMvc
class WorkoutSessionControllerTest {
    private static final long A = 116001L;
    private static final long B = 116002L;
    private static final String BASE = "/api/v1/workout-sessions";
    private static final String START = "2026-10-20T18:00:00+09:00";
    private static final String END = "2026-10-20T19:00:00+09:00";
    private static final String DONE = "2026-10-20T18:30:00+09:00";
    private static final JsonMapper MAPPER = JsonMapper.builder().build();
    @Autowired MockMvc mvc;
    @Autowired WorkoutSessionService service;
    @Autowired WorkoutScheduleRepository schedules;
    @Autowired ExerciseRepository catalog;
    @Autowired JdbcTemplate jdbc;
    @Autowired JwtTokenService tokens;
    @MockitoBean MemberOnboardingStatus onboarding;
    @MockitoBean FirstRecordBadgeAwarder badgeAwarder;
    @MockitoBean FirstRecordBadgeQuery badgeQuery;
    @MockitoSpyBean WorkoutSessionRepository sessions;
    private long exerciseId;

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
        exerciseId = exercise("s116", true, ExerciseRecordType.WEIGHT_REPS);
    }

    /**
     * 지급기와 획득 조회는 저장 경로 밖의 규칙이므로 여기서는 고정한다. 응답의 newBadges는 지급기의 반환값이 아니라 조회 결과다(플랜 S15P31E101-790
     * D5). 실제 지급과 조회는 WorkoutBadgeAwardIntegrationTest가 본다.
     */
    @BeforeEach
    void stubBadgeAwarder() {
        given(badgeAwarder.award(anyLong(), anyString())).willReturn(List.of());
        given(badgeQuery.earnedSince(anyLong(), anyString(), any())).willReturn(List.of());
    }

    // 589 T8. 응답의 newBadges는 세션의 생성 시각 이후에 받은 첫 기록 뱃지를 조회한 결과다(플랜 S15P31E101-790 D5)
    @Test
    void 첫_완료_운동을_올리면_새로_받은_뱃지를_응답에_담는다() throws Exception {
        given(badgeQuery.earnedSince(eq(A), eq("WORKOUT"), any()))
                .willReturn(List.of(workoutFirstRecord()));

        upload(A, freeWorkout(UUID.randomUUID()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.newBadges.length()").value(1))
                .andExpect(jsonPath("$.data.newBadges[0].code").value("WORKOUT_FIRST_RECORD"))
                .andExpect(jsonPath("$.data.newBadges[0].name").value("운동 첫 기록"))
                .andExpect(jsonPath("$.data.newBadges[0].description").value("첫 완료 운동을 저장했다"))
                .andExpect(jsonPath("$.data.newBadges[0].category").value("WORKOUT"))
                .andExpect(jsonPath("$.data.newBadges[0].conditionKind").value("FIRST_RECORD"))
                .andExpect(jsonPath("$.data.newBadges[0].threshold").value(1))
                .andExpect(
                        jsonPath("$.data.newBadges[0].earnedAt")
                                .value("2026-10-20T19:00:00+09:00"));

        verify(badgeAwarder, times(1)).award(A, "WORKOUT");
        verify(badgeQuery, times(1)).earnedSince(A, "WORKOUT", createdAt());
    }

    // 589 T9를 790 D5에 맞춰 바꿨다. 재전송에도 지급을 시도하고, 처음 저장한 시각을 기준으로 조회해 같은 목록을 돌려준다
    @Test
    void 같은_clientUuid로_다시_올려도_같은_첫_기록_뱃지를_돌려준다() throws Exception {
        UUID uuid = UUID.randomUUID();
        var body = freeWorkout(uuid);
        given(badgeQuery.earnedSince(eq(A), eq("WORKOUT"), any()))
                .willReturn(List.of(workoutFirstRecord()));
        upload(A, body).andExpect(status().isCreated());

        upload(A, body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.newBadges.length()").value(1))
                .andExpect(jsonPath("$.data.newBadges[0].code").value("WORKOUT_FIRST_RECORD"));

        verify(badgeAwarder, times(2)).award(A, "WORKOUT");
        verify(badgeQuery, times(2)).earnedSince(A, "WORKOUT", createdAt());
    }

    // 589 T10
    @Test
    void PR과_뱃지는_서로_다른_칸으로_나간다() throws Exception {
        upload(A, freeWorkout(UUID.randomUUID()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.newRecords.length()").value(0));
        var heavier = freeWorkout(UUID.randomUUID());
        values(performedSet(heavier), "actual").put("weightKg", 80);
        given(badgeQuery.earnedSince(eq(A), eq("WORKOUT"), any()))
                .willReturn(List.of(workoutFirstRecord()));

        upload(A, heavier)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.newRecords.length()").value(1))
                .andExpect(jsonPath("$.data.newRecords[0].exerciseId").value(exerciseId))
                .andExpect(jsonPath("$.data.newRecords[0].weightKg").value(80))
                .andExpect(jsonPath("$.data.newBadges.length()").value(1))
                .andExpect(jsonPath("$.data.newBadges[0].code").value("WORKOUT_FIRST_RECORD"));
    }

    // 지시서 바꿀 동작 5. 첫 기록 지급이 예외를 던지면 응답은 201이고 newBadges는 빈 목록이다. 이때 조회를 부르지 않는다
    @Test
    void 지급기가_실패해도_운동_기록은_저장되고_응답은_정상이다() throws Exception {
        given(badgeAwarder.award(eq(A), anyString())).willThrow(new IllegalStateException("지급 실패"));
        given(badgeQuery.earnedSince(eq(A), anyString(), any()))
                .willReturn(List.of(workoutFirstRecord()));

        upload(A, freeWorkout(UUID.randomUUID()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.newBadges.length()").value(0));

        verify(badgeQuery, never()).earnedSince(anyLong(), anyString(), any());
        assertThat(sessionCount()).isEqualTo(1);
    }

    // 지시서 바꿀 동작 5. 조회가 실패해도 응답은 201이고 newBadges는 빈 목록이다
    @Test
    void 조회가_실패해도_운동_기록은_저장되고_응답은_정상이다() throws Exception {
        given(badgeQuery.earnedSince(eq(A), anyString(), any()))
                .willThrow(new IllegalStateException("조회 실패"));

        upload(A, freeWorkout(UUID.randomUUID()))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.newBadges.length()").value(0));

        assertThat(sessionCount()).isEqualTo(1);
    }

    // 지시서 바꿀 동작 4. 다른 내용, 삭제된 ID, 다른 회원의 ID는 저장하지 않은 요청이므로 지급도 조회도 하지 않는다
    @Test
    void 충돌과_삭제와_다른_회원의_ID에서는_지급도_조회도_하지_않는다() throws Exception {
        UUID uuid = UUID.randomUUID();
        upload(A, body(uuid)).andExpect(status().isCreated());
        clearInvocations(badgeAwarder, badgeQuery);

        var changed = body(uuid);
        values(performedSet(changed), "actual").put("weightKg", 50);
        error(upload(A, changed), 409, "WORKOUT_SESSION_CONTENT_CONFLICT");
        error(upload(B, body(uuid)), 409, "WORKOUT_SESSION_CLIENT_UUID_CONFLICT");
        service.delete(A, uuid);
        error(upload(A, body(uuid)), 409, "WORKOUT_SESSION_DELETED");

        verifyNoInteractions(badgeAwarder, badgeQuery);
    }

    /** 방금 저장한 세션 하나의 생성 시각이다. 조회 기준이 이 값인지 볼 때 쓴다 */
    private LocalDateTime createdAt() {
        return jdbc.queryForObject("select created_at from workout_session", LocalDateTime.class);
    }

    private static GrowthBadge workoutFirstRecord() {
        return new GrowthBadge(
                "WORKOUT_FIRST_RECORD",
                "운동 첫 기록",
                "첫 완료 운동을 저장했다",
                "WORKOUT",
                "FIRST_RECORD",
                1,
                OffsetDateTime.of(2026, 10, 20, 19, 0, 0, 0, ZoneOffset.ofHours(9)));
    }

    @AfterEach
    void cleanup() {
        jdbc.update("delete from routine_schedule where member_id in (?, ?)", A, B);
        jdbc.update("delete from workout_record_set");
        jdbc.update("delete from workout_record_exercise");
        jdbc.update("delete from workout_record");
        jdbc.update("delete from workout_session");
        jdbc.update("delete from exercise where source_id like 's116%'");
    }

    @Test
    void uploadReturnsTotalVolumeKg() throws Exception {
        UUID uuid = UUID.randomUUID();
        var body = freeWorkout(uuid);
        upload(A, body)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.totalVolumeKg").value(385));
        upload(A, body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalVolumeKg").value(385));
    }

    @Test
    void createReturnsCreatedSession() throws Exception {
        UUID uuid = UUID.randomUUID();
        ResultActions result = upload(A, freeWorkout(uuid)).andExpect(status().isCreated());
        JsonNode data = data(result);
        result.andExpect(
                header().string(HttpHeaders.LOCATION, BASE + "/" + data.path("id").asLong()));
        assertThat(data.path("clientUuid").asText()).isEqualTo(uuid.toString());
        assertThat(sessionCount()).isEqualTo(1);
    }

    @Test
    void createKeepsRoutineSource() throws Exception {
        UUID uuid = UUID.randomUUID();
        upload(A, body(uuid)).andExpect(status().isCreated());
        assertThat(service.store(A, uuid, WorkoutRecordFixtures.data(exerciseId)).status())
                .isEqualTo(WorkoutSessionStoreResult.Status.REPLAY);
    }

    @Test
    void storesConvertedContentExactly() throws Exception {
        long other = exercise("s116-plank", true, ExerciseRecordType.DURATION);
        var start =
                List.<Object>of(
                        exerciseMap(
                                3,
                                null,
                                exerciseId,
                                "WEIGHT_REPS",
                                "EXTERNAL",
                                60,
                                false,
                                List.of(
                                        set(
                                                2,
                                                null,
                                                Map.of("weightKg", 40, "reps", 12),
                                                null,
                                                "PENDING",
                                                null),
                                        set(
                                                4,
                                                null,
                                                Map.of("weightKg", 62.5, "reps", 6),
                                                null,
                                                "PENDING",
                                                null))),
                        exerciseMap(
                                5,
                                null,
                                other,
                                "DURATION",
                                "NONE",
                                30,
                                false,
                                List.of(
                                        set(
                                                1,
                                                null,
                                                Map.of("durationSeconds", 45),
                                                null,
                                                "PENDING",
                                                null))));
        var performed =
                List.<Object>of(
                        exerciseMap(
                                2,
                                5,
                                other,
                                "DURATION",
                                "NONE",
                                30,
                                true,
                                List.of(
                                        set(
                                                1,
                                                1,
                                                Map.of("durationSeconds", 45),
                                                null,
                                                "SKIPPED",
                                                null))),
                        exerciseMap(
                                7,
                                3,
                                exerciseId,
                                "WEIGHT_REPS",
                                "EXTERNAL",
                                60,
                                false,
                                List.of(
                                        set(
                                                1,
                                                4,
                                                Map.of("weightKg", 62.5, "reps", 6),
                                                Map.of("weightKg", 60, "reps", 5),
                                                "COMPLETED",
                                                "2026-10-20T09:20:00.123456Z"),
                                        set(
                                                3,
                                                2,
                                                Map.of("weightKg", 40, "reps", 12),
                                                Map.of("weightKg", 42.5, "reps", 10),
                                                "COMPLETED",
                                                "2026-10-20T09:40:00Z"),
                                        set(
                                                6,
                                                null,
                                                Map.of("weightKg", 35, "reps", 15),
                                                null,
                                                "PENDING",
                                                null))));
        var body = new HashMap<String, Object>();
        UUID uuid = UUID.randomUUID();
        body.put("clientUuid", uuid.toString());
        body.put("routineId", 77);
        body.put("routineName", "하체 B");
        body.put("startedAt", "2026-10-20T09:00:00Z");
        body.put("endedAt", "2026-10-20T10:00:00+00:00");
        body.put("startExercises", start);
        body.put("performedExercises", performed);
        upload(A, body).andExpect(status().isCreated());

        LocalDateTime base = LocalDateTime.of(2026, 10, 20, 18, 0);
        var expected =
                new WorkoutRecordData(
                        77L,
                        null,
                        null,
                        "하체 B",
                        base,
                        base.plusHours(1),
                        List.of(
                                expectedExercise(
                                        3,
                                        null,
                                        exerciseId,
                                        ExerciseRecordType.WEIGHT_REPS,
                                        ExerciseWeightType.EXTERNAL,
                                        false,
                                        List.of(
                                                expectedSet(
                                                        2,
                                                        null,
                                                        weightReps("40", 12),
                                                        null,
                                                        WorkoutRecordSetStatus.PENDING,
                                                        null),
                                                expectedSet(
                                                        4,
                                                        null,
                                                        weightReps("62.5", 6),
                                                        null,
                                                        WorkoutRecordSetStatus.PENDING,
                                                        null))),
                                expectedExercise(
                                        5,
                                        null,
                                        other,
                                        ExerciseRecordType.DURATION,
                                        ExerciseWeightType.NONE,
                                        false,
                                        List.of(
                                                expectedSet(
                                                        1,
                                                        null,
                                                        new WorkoutRecordValues(null, null, 45),
                                                        null,
                                                        WorkoutRecordSetStatus.PENDING,
                                                        null)))),
                        List.of(
                                expectedExercise(
                                        2,
                                        5,
                                        other,
                                        ExerciseRecordType.DURATION,
                                        ExerciseWeightType.NONE,
                                        true,
                                        List.of(
                                                expectedSet(
                                                        1,
                                                        1,
                                                        new WorkoutRecordValues(null, null, 45),
                                                        null,
                                                        WorkoutRecordSetStatus.SKIPPED,
                                                        null))),
                                expectedExercise(
                                        7,
                                        3,
                                        exerciseId,
                                        ExerciseRecordType.WEIGHT_REPS,
                                        ExerciseWeightType.EXTERNAL,
                                        false,
                                        List.of(
                                                expectedSet(
                                                        1,
                                                        4,
                                                        weightReps("62.5", 6),
                                                        weightReps("60", 5),
                                                        WorkoutRecordSetStatus.COMPLETED,
                                                        base.plusMinutes(20)
                                                                .plusNanos(123_456_000)),
                                                expectedSet(
                                                        3,
                                                        2,
                                                        weightReps("40", 12),
                                                        weightReps("42.5", 10),
                                                        WorkoutRecordSetStatus.COMPLETED,
                                                        base.plusMinutes(40)),
                                                expectedSet(
                                                        6,
                                                        null,
                                                        weightReps("35", 15),
                                                        null,
                                                        WorkoutRecordSetStatus.PENDING,
                                                        null)))));
        // 같은 UUID로 기대 내용을 다시 저장해 REPLAY면 저장된 두 구성이 기대값과 모두 같다(-115 내용 비교).
        assertThat(service.store(A, uuid, expected).status())
                .isEqualTo(WorkoutSessionStoreResult.Status.REPLAY);
    }

    @Test
    void replayReturnsExistingSession() throws Exception {
        UUID uuid = UUID.randomUUID();
        long id = data(upload(A, body(uuid))).path("id").asLong();
        JsonNode data = data(upload(A, body(uuid)).andExpect(status().isOk()));
        assertThat(data.path("id").asLong()).isEqualTo(id);
        assertThat(data.path("clientUuid").asText()).isEqualTo(uuid.toString());
        assertThat(sessionCount()).isEqualTo(1);
    }

    @Test
    void replayIgnoresNotationDifferences() throws Exception {
        UUID uuid = UUID.randomUUID();
        long id = data(upload(A, body(uuid))).path("id").asLong();
        var same = body(uuid);
        same.put("startedAt", "2026-10-20T09:00:00Z");
        same.put("endedAt", "2026-10-20T10:00:00+00:00");
        performedSet(same).put("completedAt", "2026-10-20T09:30:00Z");
        values(performedSet(same), "actual").put("weightKg", new BigDecimal("55.0"));
        assertThat(data(upload(A, same).andExpect(status().isOk())).path("id").asLong())
                .isEqualTo(id);
    }

    @Test
    void rejectsDifferentContentForSameUuid() throws Exception {
        UUID uuid = UUID.randomUUID();
        upload(A, body(uuid)).andExpect(status().isCreated());
        var changed = body(uuid);
        values(performedSet(changed), "actual").put("weightKg", 50);
        error(upload(A, changed), 409, "WORKOUT_SESSION_CONTENT_CONFLICT");
        assertThat(
                        jdbc.queryForObject(
                                "select weight_kg from workout_record_set where status = 'COMPLETED'",
                                BigDecimal.class))
                .isEqualByComparingTo("55");
    }

    @Test
    void rejectsDeletedUuid() throws Exception {
        UUID uuid = UUID.randomUUID();
        upload(A, body(uuid)).andExpect(status().isCreated());
        service.delete(A, uuid);
        error(upload(A, body(uuid)), 409, "WORKOUT_SESSION_DELETED");
        assertThat(jdbc.queryForObject("select count(*) from workout_record", Long.class)).isZero();
    }

    @Test
    void rejectsUuidOwnedByOtherMember() throws Exception {
        UUID uuid = UUID.randomUUID();
        upload(A, body(uuid)).andExpect(status().isCreated());
        var other = body(uuid);
        values(performedSet(other), "actual").put("weightKg", 50);
        for (var request : List.of(body(uuid), other)) {
            error(upload(B, request), 409, "WORKOUT_SESSION_CLIENT_UUID_CONFLICT");
        }
        assertThat(
                        jdbc.queryForObject(
                                "select member_id from workout_session where client_uuid = ?",
                                Long.class,
                                uuid.toString()))
                .isEqualTo(A);
        assertThat(sessionCount()).isEqualTo(1);
    }

    @Test
    void rejectsAlreadyCompletedSchedule() throws Exception {
        long scheduleId = schedule(A);
        var first = scheduled(body(UUID.randomUUID()), scheduleId);
        upload(A, first).andExpect(status().isCreated());
        error(
                upload(A, scheduled(body(UUID.randomUUID()), scheduleId)),
                409,
                "WORKOUT_SCHEDULE_ALREADY_COMPLETED");
        assertThat(sessionCount()).isEqualTo(1);
    }

    @Test
    void linksOwnScheduleOnCreate() throws Exception {
        long scheduleId = schedule(A);
        long id =
                data(upload(A, scheduled(body(UUID.randomUUID()), scheduleId))).path("id").asLong();
        assertThat(schedules.findById(scheduleId).orElseThrow().getCompletedSessionId())
                .isEqualTo(id);
    }

    @Test
    void rejectsMalformedBody() throws Exception {
        List<String> bodies = new ArrayList<>();
        var noUuid = body(UUID.randomUUID());
        noUuid.remove("clientUuid");
        bodies.add(json(noUuid));
        var noStart = body(UUID.randomUUID());
        noStart.remove("startedAt");
        bodies.add(json(noStart));
        var badUuid = body(UUID.randomUUID());
        badUuid.put("clientUuid", "not-a-uuid");
        bodies.add(json(badUuid));
        var badEnum = body(UUID.randomUUID());
        performedSet(badEnum).put("status", "DONE");
        bodies.add(json(badEnum));
        var floatReps = body(UUID.randomUUID());
        values(performedSet(floatReps), "actual").put("reps", 7.5);
        bodies.add(json(floatReps));
        bodies.add("{");
        for (String request : bodies) {
            error(upload(A, request), 400, "INVALID_INPUT");
        }
        assertThat(sessionCount()).isZero();
    }

    @Test
    void rejectsModelViolations() throws Exception {
        var future = body(UUID.randomUUID());
        future.put(
                "endedAt",
                OffsetDateTime.now(ZoneId.of("Asia/Seoul"))
                        .truncatedTo(ChronoUnit.SECONDS)
                        .plusDays(1)
                        .toString());
        var noCompleted = body(UUID.randomUUID());
        performedSet(noCompleted).put("status", "PENDING");
        performedSet(noCompleted).put("actual", null);
        performedSet(noCompleted).put("completedAt", null);
        var heavy = body(UUID.randomUUID());
        values(performedSet(heavy), "actual").put("weightKg", new BigDecimal("1000.01"));
        for (var request : List.of(future, noCompleted, heavy)) {
            error(upload(A, request), 400, "INVALID_INPUT");
        }
        assertThat(sessionCount()).isZero();
    }

    @Test
    void rejectsUnknownExercise() throws Exception {
        long missing = exerciseId + 100_000;
        // 대응 순번을 끊어 한쪽 구성에만 없는 종목이 남게 한다.
        for (String composition : List.of("startExercises", "performedExercises")) {
            var request = body(UUID.randomUUID());
            exercise(request, "performedExercises").put("originStartOrder", null);
            performedSet(request).put("originStartSetNo", null);
            exercise(request, composition).put("exerciseId", missing);
            error(upload(A, request), 400, "INVALID_INPUT");
        }
        assertThat(sessionCount()).isZero();
    }

    @Test
    void acceptsDiscontinuedOrChangedExercise() throws Exception {
        long discontinued = exercise("s116-off", false, ExerciseRecordType.WEIGHT_REPS);
        long changed = exercise("s116-reps", true, ExerciseRecordType.REPS);
        for (long id : List.of(discontinued, changed)) {
            var request = body(UUID.randomUUID());
            exercise(request, "performedExercises").put("exerciseId", id);
            exercise(request, "startExercises").put("exerciseId", id);
            upload(A, request).andExpect(status().isCreated());
        }
    }

    @Test
    void acceptsOldRecord() throws Exception {
        var old = body(UUID.randomUUID());
        OffsetDateTime start =
                OffsetDateTime.now(ZoneId.of("Asia/Seoul"))
                        .truncatedTo(ChronoUnit.SECONDS)
                        .minusDays(400);
        old.put("startedAt", start.toString());
        old.put("endedAt", start.plusHours(1).toString());
        performedSet(old).put("completedAt", start.plusMinutes(30).toString());
        upload(A, old).andExpect(status().isCreated());
    }

    @Test
    void requiresAuthenticationAndOnboarding() throws Exception {
        for (String token : List.of("", "Bearer invalid")) {
            var request =
                    post(BASE)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(json(body(UUID.randomUUID())));
            if (!token.isEmpty()) request.header(HttpHeaders.AUTHORIZATION, token);
            error(mvc.perform(request), 401, "UNAUTHORIZED");
        }
        given(onboarding.isOnboarded(A)).willReturn(false);
        error(upload(A, body(UUID.randomUUID())), 403, "MEMBER_NOT_ONBOARDED");
        assertThat(sessionCount()).isZero();
    }

    @Test
    void firstSaveRaceIsRetryableServerError() throws Exception {
        doThrow(new DataIntegrityViolationException("uk_workout_session_client_uuid"))
                .when(sessions)
                .saveAndFlush(any());
        error(upload(A, body(UUID.randomUUID())), 500, "INTERNAL_ERROR");
        assertThat(sessionCount()).isZero();
    }

    @Test
    void apiDocsDescribeUploadOperation() throws Exception {
        JsonNode root =
                MAPPER.readTree(
                        mvc.perform(get("/v3/api-docs"))
                                .andExpect(status().isOk())
                                .andReturn()
                                .getResponse()
                                .getContentAsString(StandardCharsets.UTF_8));
        assertUploadOperation(root);
    }

    @Test
    void storedContractDescribesUploadOperation() throws Exception {
        assertUploadOperation(
                MAPPER.readTree(Files.readString(Path.of("../contracts/openapi.json"))));
    }

    private static void assertUploadOperation(JsonNode root) {
        JsonNode path = root.path("paths").path(BASE);
        // 같은 경로에 기록 목록 GET(S15P31E101-101)이 있으므로 업로드 POST만 있고 다른 쓰기 메서드가 없는지 본다.
        assertThat(path.has("post")).isTrue();
        assertThat(path.has("put") || path.has("patch") || path.has("delete")).isFalse();
        assertThat(path.path("post").path("operationId").asText())
                .isEqualTo("uploadWorkoutSession");
        assertThat(StreamSupport.stream(path.path("post").path("parameters").spliterator(), false))
                .isEmpty();
        JsonNode op = path.path("post");
        for (String code : List.of("200", "201"))
            assertThat(op.path("responses").path(code).path("content").has("application/json"))
                    .isTrue();
        for (String code : List.of("400", "401", "403", "409"))
            assertThat(
                            op.path("responses")
                                    .path(code)
                                    .path("content")
                                    .path("application/json")
                                    .path("schema")
                                    .path("$ref")
                                    .asText())
                    .as(code)
                    .isEqualTo("#/components/schemas/ApiResponseVoid");
        assertThat(op.path("description").asText())
                .contains(
                        "WORKOUT_SESSION_CONTENT_CONFLICT",
                        "WORKOUT_SESSION_DELETED",
                        "WORKOUT_SESSION_CLIENT_UUID_CONFLICT",
                        "WORKOUT_SCHEDULE_ALREADY_COMPLETED");
        JsonNode schemas = root.path("components").path("schemas");
        JsonNode request = schemas.path("WorkoutSessionUploadRequest");
        assertThat(strings(request.path("required")))
                .containsExactlyInAnyOrder(
                        "clientUuid",
                        "startedAt",
                        "endedAt",
                        "startExercises",
                        "performedExercises");
        assertThat(request.path("properties").has("memberId")).isFalse();
        assertThat(strings(schemas.path("WorkoutSessionExerciseRequest").path("required")))
                .containsExactlyInAnyOrder(
                        "sortOrder",
                        "exerciseId",
                        "exerciseName",
                        "recordType",
                        "weightType",
                        "restSeconds",
                        "sets");
        JsonNode set = schemas.path("WorkoutSessionSetRequest");
        // actual은 수행값 객체 또는 null이다. $ref 옆의 type은 함께 적용되므로 대안 목록으로 표현해야 한다.
        JsonNode actual = set.path("properties").path("actual");
        assertThat(actual.has("type")).as(actual.toString()).isFalse();
        assertThat(actual.has("$ref")).as("actual $ref").isFalse();
        JsonNode alternatives = actual.has("oneOf") ? actual.path("oneOf") : actual.path("anyOf");
        assertThat(
                        StreamSupport.stream(alternatives.spliterator(), false)
                                .map(
                                        a ->
                                                a.has("$ref")
                                                        ? a.path("$ref").asText()
                                                        : a.path("type").asText())
                                .toList())
                .containsExactlyInAnyOrder(
                        "#/components/schemas/WorkoutSessionValuesRequest", "null");
        assertThat(set.path("properties").path("target").path("$ref").asText())
                .isEqualTo("#/components/schemas/WorkoutSessionValuesRequest");
        assertThat(strings(set.path("required")))
                .containsExactlyInAnyOrder("setNo", "target", "status");
        assertThat(strings(set.path("properties").path("status").path("enum")))
                .containsExactly("PENDING", "COMPLETED", "SKIPPED");
        assertThat(strings(schemas.path("WorkoutSessionUploadResponse").path("required")))
                .containsExactlyInAnyOrder(
                        "id", "clientUuid", "totalVolumeKg", "newRecords", "newBadges");
    }

    private long exercise(String source, boolean active, ExerciseRecordType type) {
        return catalog.saveAndFlush(
                        new Exercise(
                                source,
                                source,
                                source,
                                BodyPart.CHEST,
                                Equipment.BARBELL,
                                active,
                                new ExerciseRecordingPolicy(
                                        type,
                                        type == ExerciseRecordType.WEIGHT_REPS
                                                ? ExerciseWeightType.EXTERNAL
                                                : ExerciseWeightType.NONE)))
                .getId();
    }

    /** 일정 루트 규칙을 통과하도록 예정일을 "오늘"로 넘겨 저장한다. 루틴은 H2에서 FK가 없어 ID만 쓴다. */
    private long schedule(long owner) {
        LocalDate date = LocalDate.of(2026, 10, 20);
        return schedules.saveAndFlush(WorkoutSchedule.create(owner, 99L, date, date)).getId();
    }

    private static Map<String, Object> scheduled(Map<String, Object> body, long scheduleId) {
        body.put("scheduleId", scheduleId);
        body.put("scheduledDate", "2026-10-20");
        return body;
    }

    /** WorkoutRecordFixtures.data와 같은 기록이다. 루틴 출처, 시작 60kg×8, 수행 55kg×7 한 세트. */
    private Map<String, Object> body(UUID uuid) {
        var startSet = set(1, null, Map.of("weightKg", 60, "reps", 8), null, "PENDING", null);
        var performedSet =
                set(
                        1,
                        1,
                        Map.of("weightKg", 60, "reps", 8),
                        Map.of("weightKg", 55, "reps", 7),
                        "COMPLETED",
                        DONE);
        var body = new HashMap<String, Object>();
        body.put("clientUuid", uuid.toString());
        body.put("routineId", 99);
        body.put("routineName", "상체");
        body.put("startedAt", START);
        body.put("endedAt", END);
        body.put("startExercises", new ArrayList<>(List.of(exercise(null, startSet))));
        body.put("performedExercises", new ArrayList<>(List.of(exercise(1, performedSet))));
        return body;
    }

    /** 출처 없는 자유 운동이다. 시작 구성이 비어 있고 수행 종목·세트에 대응 순번이 없다. */
    private Map<String, Object> freeWorkout(UUID uuid) {
        var body = body(uuid);
        body.remove("routineId");
        body.remove("routineName");
        body.put("startExercises", new ArrayList<>());
        exercise(body, "performedExercises").put("originStartOrder", null);
        performedSet(body).put("originStartSetNo", null);
        return body;
    }

    private static Map<String, Object> exerciseMap(
            int order,
            Integer origin,
            long id,
            String recordType,
            String weightType,
            int rest,
            boolean skipped,
            List<Map<String, Object>> sets) {
        var exercise = new HashMap<String, Object>();
        exercise.put("sortOrder", order);
        exercise.put("originStartOrder", origin);
        exercise.put("exerciseId", id);
        exercise.put("exerciseName", "종목" + order);
        exercise.put("recordType", recordType);
        exercise.put("weightType", weightType);
        exercise.put("restSeconds", rest);
        exercise.put("skipped", skipped);
        exercise.put("sets", sets);
        return exercise;
    }

    /** 요청의 휴식은 DURATION 종목 30초, 그 밖 60초다. */
    private static WorkoutRecordData.ExerciseData expectedExercise(
            int order,
            Integer origin,
            long id,
            ExerciseRecordType recordType,
            ExerciseWeightType weightType,
            boolean skipped,
            List<WorkoutRecordData.SetData> sets) {
        return new WorkoutRecordData.ExerciseData(
                order,
                origin,
                id,
                "종목" + order,
                recordType,
                weightType,
                recordType == ExerciseRecordType.DURATION ? 30 : 60,
                skipped,
                sets);
    }

    private static WorkoutRecordData.SetData expectedSet(
            int no,
            Integer origin,
            WorkoutRecordValues target,
            WorkoutRecordValues actual,
            WorkoutRecordSetStatus status,
            LocalDateTime completedAt) {
        return new WorkoutRecordData.SetData(no, origin, target, actual, status, completedAt);
    }

    private static WorkoutRecordValues weightReps(String weightKg, int reps) {
        return new WorkoutRecordValues(new BigDecimal(weightKg), reps, null);
    }

    private Map<String, Object> exercise(Integer origin, Map<String, Object> set) {
        var exercise = new HashMap<String, Object>();
        exercise.put("sortOrder", 1);
        exercise.put("originStartOrder", origin);
        exercise.put("exerciseId", exerciseId);
        exercise.put("exerciseName", "벤치프레스");
        exercise.put("recordType", "WEIGHT_REPS");
        exercise.put("weightType", "EXTERNAL");
        exercise.put("restSeconds", 90);
        exercise.put("skipped", false);
        exercise.put("sets", new ArrayList<>(List.of(set)));
        return exercise;
    }

    private static Map<String, Object> set(
            int no,
            Integer origin,
            Map<String, Object> target,
            Map<String, Object> actual,
            String status,
            String completedAt) {
        var set = new HashMap<String, Object>();
        set.put("setNo", no);
        set.put("originStartSetNo", origin);
        set.put("target", new HashMap<>(target));
        set.put("actual", actual == null ? null : new HashMap<>(actual));
        set.put("status", status);
        set.put("completedAt", completedAt);
        return set;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> exercise(Map<String, Object> body, String composition) {
        return ((List<Map<String, Object>>) body.get(composition)).getFirst();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> performedSet(Map<String, Object> body) {
        return ((List<Map<String, Object>>) exercise(body, "performedExercises").get("sets"))
                .getFirst();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> values(Map<String, Object> set, String key) {
        return (Map<String, Object>) set.get(key);
    }

    private long sessionCount() {
        return jdbc.queryForObject("select count(*) from workout_session", Long.class);
    }

    private ResultActions upload(long member, Map<String, Object> body) throws Exception {
        return upload(member, json(body));
    }

    private ResultActions upload(long member, String body) throws Exception {
        return mvc.perform(
                post(BASE)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body)
                        .header(
                                HttpHeaders.AUTHORIZATION,
                                "Bearer "
                                        + tokens.createAccessToken(
                                                new AuthenticatedMember(member, MemberRole.USER),
                                                UUID.randomUUID().toString())));
    }

    private static String json(Map<String, Object> body) {
        return MAPPER.writeValueAsString(body);
    }

    private static void error(ResultActions result, int status, String code) throws Exception {
        result.andExpect(status().is(status))
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.data").value((Object) null))
                .andExpect(jsonPath("$.error.code").value(code));
    }

    private static JsonNode data(ResultActions result) throws Exception {
        return MAPPER.readTree(
                        result.andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8))
                .path("data");
    }

    private static List<String> strings(JsonNode node) {
        return StreamSupport.stream(node.spliterator(), false).map(JsonNode::asText).toList();
    }
}

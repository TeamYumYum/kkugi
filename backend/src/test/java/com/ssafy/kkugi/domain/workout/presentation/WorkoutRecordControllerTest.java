package com.ssafy.kkugi.domain.workout.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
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

/** 실제 저장 서비스로 기록을 만든 뒤 조회 HTTP 응답을 검증한다. 플랜 T1-T15. */
@SpringBootTest
@AutoConfigureMockMvc
class WorkoutRecordControllerTest {
    private static final long A = 101001L;
    private static final long B = 101002L;
    private static final String BASE = "/api/v1/workout-sessions";
    private static final LocalDate DAY = LocalDate.of(2025, 3, 21);
    @Autowired MockMvc mvc;
    @Autowired WorkoutSessionService sessions;
    @Autowired ExerciseRepository catalog;
    @Autowired JdbcTemplate jdbc;
    @Autowired PersonalRecordRepository personalRecords;
    @Autowired PlatformTransactionManager transactions;
    @Autowired JwtTokenService tokens;
    @MockitoBean MemberOnboardingStatus onboarding;
    private long exerciseId;
    private long otherExerciseId;

    private record Saved(long id, UUID uuid, WorkoutRecordData data) {}

    @Test
    void detailReturnsTotalVolumeKg() throws Exception {
        LocalDateTime start = DAY.atTime(9, 0);
        var saved =
                store(
                        A,
                        performed(
                                start, perf(1, exerciseId, true, done(1, "62.5", start), skip(2))));
        call(get(BASE + "/" + saved.id()), A)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalVolumeKg").value(500));
    }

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
                                        "s101",
                                        "s101",
                                        "s101",
                                        BodyPart.CHEST,
                                        Equipment.BARBELL,
                                        true,
                                        new ExerciseRecordingPolicy(
                                                ExerciseRecordType.WEIGHT_REPS,
                                                ExerciseWeightType.EXTERNAL)))
                        .getId();
        otherExerciseId =
                catalog.saveAndFlush(
                                new Exercise(
                                        "s101b",
                                        "s101b",
                                        "s101b",
                                        BodyPart.BACK,
                                        Equipment.BODYWEIGHT,
                                        true,
                                        new ExerciseRecordingPolicy(
                                                ExerciseRecordType.REPS, ExerciseWeightType.NONE)))
                        .getId();
    }

    @AfterEach
    void cleanup() {
        new TransactionTemplate(transactions)
                .executeWithoutResult(
                        status -> {
                            jdbc.update(
                                    "delete from personal_record where member_id in (?, ?)", A, B);
                            String sessionsOf =
                                    "select id from workout_session where member_id in (?, ?)";
                            String recordsOf =
                                    "select id from workout_record where session_id in ("
                                            + sessionsOf
                                            + ")";
                            String exercisesOf =
                                    "select id from workout_record_exercise where record_id in ("
                                            + recordsOf
                                            + ")";
                            jdbc.update(
                                    "delete from workout_record_set where record_exercise_id in ("
                                            + exercisesOf
                                            + ")",
                                    A,
                                    B);
                            jdbc.update(
                                    "delete from workout_record_exercise where id in ("
                                            + exercisesOf
                                            + ")",
                                    A,
                                    B);
                            jdbc.update(
                                    "delete from workout_record where id in (" + recordsOf + ")",
                                    A,
                                    B);
                            jdbc.update(
                                    "delete from workout_session where member_id in (?, ?)", A, B);
                            jdbc.update(
                                    "delete from exercise where source_id in ('s101', 's101b')");
                        });
    }

    @Test
    void listAttributesByEndTimeInSeoul() throws Exception {
        LocalDateTime midnight = DAY.atStartOfDay();
        long crossed = store(A, free(midnight.minusMinutes(30), midnight.plusMinutes(30))).id();
        long exact = store(A, free(midnight.minusHours(1), midnight)).id();
        long last =
                store(A, free(midnight.plusHours(23), midnight.plusDays(1).minusNanos(1000))).id();
        store(A, free(midnight.plusHours(23), midnight.plusDays(1)));
        long tieFirst = store(A, free(midnight.plusHours(11), midnight.plusHours(12))).id();
        long tieSecond = store(A, free(midnight.plusHours(10), midnight.plusHours(12))).id();
        JsonNode items = data(list(A, DAY, DAY)).path("items");
        assertThat(tieFirst).isLessThan(tieSecond);
        assertThat(ids(items)).containsExactly(exact, crossed, tieFirst, tieSecond, last);
        assertThat(OffsetDateTime.parse(items.get(4).path("endedAt").asText()))
                .isEqualTo(OffsetDateTime.parse("2025-03-21T23:59:59.999999+09:00"));
        assertThat(data(list(A, DAY.minusDays(1), DAY.minusDays(1))).path("items").isEmpty())
                .isTrue();
    }

    @Test
    void listReturnsSummaryFields() throws Exception {
        LocalDateTime start = DAY.atTime(18, 0);
        long routine = store(A, sourced(start, start.plusHours(1), 777777L, DAY)).id();
        long free = store(A, free(start.plusHours(2), start.plusHours(3))).id();
        JsonNode items = data(list(A, DAY, DAY)).path("items");
        assertThat(ids(items)).containsExactly(routine, free);
        JsonNode first = items.get(0);
        assertThat(fieldNames(first))
                .containsExactlyInAnyOrder(
                        "id",
                        "clientUuid",
                        "routineId",
                        "routineName",
                        "scheduledDate",
                        "startedAt",
                        "endedAt",
                        "exerciseCount",
                        "newRecordExercises");
        assertThat(first.path("routineId").asLong()).isEqualTo(98765L);
        assertThat(first.path("routineName").asText()).isEqualTo("상체");
        assertThat(first.path("scheduledDate").asText()).isEqualTo(DAY.toString());
        assertThat(first.path("startedAt").asText()).endsWith("+09:00");
        assertThat(OffsetDateTime.parse(first.path("startedAt").asText()))
                .isEqualTo(OffsetDateTime.parse("2025-03-21T18:00:00+09:00"));
        JsonNode second = items.get(1);
        for (String field : List.of("routineId", "routineName", "scheduledDate")) {
            assertThat(second.has(field) && second.path(field).isNull()).as(field).isTrue();
        }
    }

    // 플랜 S15P31E101-643 T1. 수행 종목 수와 이 기록이 세운 새 PR 종목이 온다. 기준선뿐인 기록은 빈 배열이다
    @Test
    void listReturnsExerciseCountAndNewRecords() throws Exception {
        LocalDateTime first = DAY.atTime(9, 0);
        LocalDateTime second = DAY.atTime(12, 0);
        long baseline =
                store(A, performed(first, perf(1, exerciseId, false, done(1, "60", first)))).id();
        long record =
                store(
                                A,
                                performed(
                                        second,
                                        perf(1, exerciseId, false, done(1, "62.5", second)),
                                        exercise(
                                                2,
                                                null,
                                                ExerciseRecordType.REPS,
                                                ExerciseWeightType.NONE,
                                                false,
                                                List.of(
                                                        new WorkoutRecordData.SetData(
                                                                1,
                                                                null,
                                                                reps(10),
                                                                reps(10),
                                                                WorkoutRecordSetStatus.COMPLETED,
                                                                second.plusMinutes(20))))))
                        .id();

        JsonNode items = data(list(A, DAY, DAY)).path("items");

        assertThat(ids(items)).containsExactly(baseline, record);
        assertThat(items.get(0).path("exerciseCount").asInt()).isEqualTo(1);
        assertThat(items.get(0).path("newRecordExercises").isArray()).isTrue();
        assertThat(items.get(0).path("newRecordExercises").isEmpty()).isTrue();
        assertThat(items.get(1).path("exerciseCount").asInt()).isEqualTo(2);
        JsonNode records = items.get(1).path("newRecordExercises");
        assertThat(records.size()).isEqualTo(1);
        assertThat(fieldNames(records.get(0)))
                .containsExactlyInAnyOrder("exerciseId", "exerciseName", "reps", "weightKg");
        assertThat(records.get(0).path("exerciseId").asLong()).isEqualTo(exerciseId);
        assertThat(records.get(0).path("exerciseName").asText()).isEqualTo("종목1");
        assertThat(records.get(0).path("reps").asInt()).isEqualTo(8);
        assertThat(records.get(0).path("weightKg").asText()).isEqualTo("62.5");
    }

    // 플랜 S15P31E101-643 T2. 완료 세트가 있는 서로 다른 종목만 센다. 전부 건너뛴 종목과 시작 구성은 세지 않는다
    @Test
    void listCountsOnlyPerformedExercisesWithCompletedSets() throws Exception {
        LocalDateTime start = DAY.atTime(9, 0);
        var data =
                new WorkoutRecordData(
                        null,
                        null,
                        null,
                        null,
                        start,
                        start.plusHours(1),
                        List.of(
                                perf(1, otherExerciseId, false, pending(1, weight("40", 8))),
                                perf(2, exerciseId, false, pending(1, weight("40", 8)))),
                        List.of(
                                perf(1, otherExerciseId, true),
                                perf(2, exerciseId, false, done(1, "40", start)),
                                perf(3, exerciseId, false, done(1, "40", start), skip(2))));
        store(A, data);

        JsonNode item = data(list(A, DAY, DAY)).path("items").get(0);

        assertThat(item.path("exerciseCount").asInt()).isEqualTo(1);
    }

    // 플랜 S15P31E101-643 T3. 한 종목에서 PR이 여럿이면 가장 무거운 한 줄만 준다
    @Test
    void listNewRecordsPicksHeaviestPerExercise() throws Exception {
        LocalDateTime first = DAY.atTime(9, 0);
        LocalDateTime second = DAY.atTime(12, 0);
        store(
                A,
                performed(
                        first,
                        perf(
                                1,
                                exerciseId,
                                false,
                                set(1, "40", 8, first),
                                set(2, "60", 5, first))));
        long record =
                store(
                                A,
                                performed(
                                        second,
                                        perf(
                                                1,
                                                exerciseId,
                                                false,
                                                set(1, "50", 8, second),
                                                set(2, "70", 5, second))))
                        .id();

        JsonNode items = data(list(A, DAY, DAY)).path("items");
        JsonNode records = items.get(1).path("newRecordExercises");

        assertThat(items.get(1).path("id").asLong()).isEqualTo(record);
        assertThat(records.size()).isEqualTo(1);
        assertThat(records.get(0).path("reps").asInt()).isEqualTo(5);
        assertThat(records.get(0).path("weightKg").asText()).isEqualTo("70");
    }

    // 플랜 S15P31E101-643 T3-2(리뷰 R1 F1). 같은 종목에서 같은 무게로 두 횟수의 PR을 세우면 횟수가 많은 줄을 준다
    @Test
    void listNewRecordsPicksMoreRepsOnEqualWeight() throws Exception {
        LocalDateTime first = DAY.atTime(9, 0);
        LocalDateTime second = DAY.atTime(12, 0);
        store(
                A,
                performed(
                        first,
                        perf(
                                1,
                                exerciseId,
                                false,
                                set(1, "60", 5, first),
                                set(2, "60", 8, first))));
        store(
                A,
                performed(
                        second,
                        perf(
                                1,
                                exerciseId,
                                false,
                                set(1, "65", 5, second),
                                set(2, "65", 8, second))));

        JsonNode records = data(list(A, DAY, DAY)).path("items").get(1).path("newRecordExercises");

        assertThat(records.size()).isEqualTo(1);
        assertThat(records.get(0).path("weightKg").asText()).isEqualTo("65");
        assertThat(records.get(0).path("reps").asInt()).isEqualTo(8);
    }

    // 플랜 S15P31E101-643 T2-2(리뷰 R2 F3). 세트가 있지만 모두 건너뛴 종목은 세지 않는다
    @Test
    void listDoesNotCountExerciseWhoseSetsAreAllSkipped() throws Exception {
        LocalDateTime start = DAY.atTime(9, 0);
        store(
                A,
                performed(
                        start,
                        perf(1, exerciseId, false, done(1, "40", start)),
                        perf(2, otherExerciseId, true, skip(1), skip(2))));

        JsonNode item = data(list(A, DAY, DAY)).path("items").get(0);

        assertThat(item.path("exerciseCount").asInt()).isEqualTo(1);
    }

    // 플랜 S15P31E101-643 T4. 다른 회원이 같은 종목·횟수로 더 무거운 PR을 세워도 섞이지 않는다
    @Test
    void listNewRecordsExcludeOtherMember() throws Exception {
        LocalDateTime first = DAY.atTime(9, 0);
        LocalDateTime second = DAY.atTime(12, 0);
        store(A, performed(first, perf(1, exerciseId, false, done(1, "60", first))));
        long record =
                store(A, performed(second, perf(1, exerciseId, false, done(1, "62.5", second))))
                        .id();
        store(B, performed(first, perf(1, exerciseId, false, done(1, "90", first))));
        store(B, performed(second, perf(1, exerciseId, false, done(1, "100", second))));
        // 리뷰 R1 F2. B의 PR 행이 A의 세션 ID를 가리켜도 섞이지 않는다. PR 조회의 회원 ID 조건이 빠지면 200kg이 이긴다
        personalRecords.insertPersonalRecordIfAbsent(
                B,
                record,
                new PersonalRecordJudge.Candidate(
                        new PersonalRecordJudge.Key(exerciseId, 8),
                        "종목1",
                        new BigDecimal("200"),
                        second.plusMinutes(10)),
                PersonalRecord.Kind.RECORD);

        JsonNode items = data(list(A, DAY, DAY)).path("items");

        assertThat(items.size()).isEqualTo(2);
        assertThat(items.get(0).path("newRecordExercises").isEmpty()).isTrue();
        JsonNode records = items.get(1).path("newRecordExercises");
        assertThat(records.size()).isEqualTo(1);
        assertThat(records.get(0).path("weightKg").asText()).isEqualTo("62.5");
    }

    @Test
    void listExcludesOtherMemberAndDeleted() throws Exception {
        LocalDateTime start = DAY.atTime(9, 0);
        long kept = store(A, free(start, start.plusHours(1))).id();
        Saved deleted = store(A, free(start.plusHours(2), start.plusHours(3)));
        store(B, free(start, start.plusHours(1)));
        sessions.delete(A, deleted.uuid());
        assertThat(ids(data(list(A, DAY, DAY)).path("items"))).containsExactly(kept);
    }

    @Test
    void listReturnsEmptyItems() throws Exception {
        ResultActions result = list(A, DAY, DAY).andExpect(jsonPath("$.success").value(true));
        assertThat(data(result).path("items").isArray()).isTrue();
        assertThat(data(result).path("items").isEmpty()).isTrue();
    }

    @Test
    void rejectsInvalidRange() throws Exception {
        error(call(get(BASE).param("to", "2025-03-21"), A), 400, "INVALID_INPUT");
        error(call(get(BASE).param("from", "2025-03-21"), A), 400, "INVALID_INPUT");
        error(
                call(get(BASE).param("from", "2025-13-01").param("to", "2025-12-31"), A),
                400,
                "INVALID_INPUT");
        error(list(A, DAY, DAY.minusDays(1)), 400, "INVALID_INPUT");
        LocalDate jan1 = LocalDate.of(2025, 1, 1);
        error(list(A, jan1, LocalDate.of(2026, 1, 2)), 400, "WORKOUT_SESSION_RANGE_INVALID");
        list(A, jan1, LocalDate.of(2026, 1, 1)).andExpect(status().isOk());
    }

    @Test
    void detailReturnsBothCompositions() throws Exception {
        LocalDateTime start = DAY.atTime(18, 0);
        LocalDateTime end = start.plusHours(1);
        var startComposition =
                List.of(
                        exercise(
                                1,
                                null,
                                ExerciseRecordType.WEIGHT_REPS,
                                ExerciseWeightType.EXTERNAL,
                                false,
                                List.of(
                                        pending(1, weight("60", 8)),
                                        pending(2, weight("60", 8)),
                                        pending(3, weight("60", 8)))),
                        exercise(
                                2,
                                null,
                                ExerciseRecordType.REPS,
                                ExerciseWeightType.NONE,
                                false,
                                List.of(pending(1, reps(10)))));
        var performedComposition =
                List.of(
                        exercise(
                                1,
                                1,
                                ExerciseRecordType.WEIGHT_REPS,
                                ExerciseWeightType.EXTERNAL,
                                true,
                                List.of(
                                        new WorkoutRecordData.SetData(
                                                1,
                                                1,
                                                weight("60", 8),
                                                weight("57.5", 7),
                                                WorkoutRecordSetStatus.COMPLETED,
                                                start.plusMinutes(10)),
                                        skippedSet(2, 2, weight("60", 8)),
                                        skippedSet(3, 3, weight("60", 8)))),
                        exercise(
                                2,
                                2,
                                ExerciseRecordType.REPS,
                                ExerciseWeightType.NONE,
                                false,
                                List.of(
                                        new WorkoutRecordData.SetData(
                                                1,
                                                1,
                                                reps(10),
                                                reps(10),
                                                WorkoutRecordSetStatus.COMPLETED,
                                                start.plusMinutes(20)))),
                        exercise(
                                3,
                                null,
                                ExerciseRecordType.DURATION,
                                ExerciseWeightType.NONE,
                                false,
                                List.of(
                                        new WorkoutRecordData.SetData(
                                                1,
                                                null,
                                                new WorkoutRecordValues(null, null, 60),
                                                new WorkoutRecordValues(null, null, 30),
                                                WorkoutRecordSetStatus.COMPLETED,
                                                end))));
        Saved saved =
                store(
                        A,
                        new WorkoutRecordData(
                                98765L,
                                777777L,
                                DAY,
                                "상체",
                                start,
                                end,
                                startComposition,
                                performedComposition));
        JsonNode detail = data(call(get(BASE + "/" + saved.id()), A).andExpect(status().isOk()));
        assertThat(detail.path("id").asLong()).isEqualTo(saved.id());
        assertThat(detail.path("clientUuid").asText()).isEqualTo(saved.uuid().toString());
        assertThat(detail.path("routineId").asLong()).isEqualTo(98765L);
        assertThat(detail.path("routineName").asText()).isEqualTo("상체");
        assertThat(detail.path("scheduleId").asLong()).isEqualTo(777777L);
        assertThat(detail.path("scheduledDate").asText()).isEqualTo(DAY.toString());
        assertThat(detail.has("memberId")).isFalse();
        assertThat(OffsetDateTime.parse(detail.path("endedAt").asText()))
                .isEqualTo(OffsetDateTime.parse("2025-03-21T19:00:00+09:00"));

        assertComposition(detail.path("startExercises"), saved.data().startComposition());
        assertComposition(detail.path("performedExercises"), saved.data().performedComposition());
        JsonNode starts = detail.path("startExercises");
        assertThat(starts.size()).isEqualTo(2);
        assertThat(starts.get(0).path("sets").size()).isEqualTo(3);
        JsonNode pendingSet = starts.get(0).path("sets").get(0);
        assertThat(pendingSet.path("status").asText()).isEqualTo("PENDING");
        assertThat(pendingSet.path("target").path("weightKg").decimalValue())
                .isEqualByComparingTo("60");
        for (String field : List.of("actual", "completedAt", "originStartSetNo")) {
            assertThat(pendingSet.has(field) && pendingSet.path(field).isNull()).as(field).isTrue();
        }
        assertThat(starts.get(0).path("originStartOrder").isNull()).isTrue();

        JsonNode performed = detail.path("performedExercises");
        assertThat(performed.size()).isEqualTo(3);
        JsonNode partial = performed.get(0);
        assertThat(partial.path("skipped").asBoolean()).isTrue();
        assertThat(partial.path("originStartOrder").asInt()).isEqualTo(1);
        assertThat(partial.path("recordType").asText()).isEqualTo("WEIGHT_REPS");
        assertThat(partial.path("weightType").asText()).isEqualTo("EXTERNAL");
        assertThat(partial.path("restSeconds").asInt()).isEqualTo(90);
        assertThat(
                        StreamSupport.stream(partial.path("sets").spliterator(), false)
                                .map(s -> s.path("status").asText())
                                .toList())
                .containsExactly("COMPLETED", "SKIPPED", "SKIPPED");
        JsonNode done = partial.path("sets").get(0);
        assertThat(done.path("originStartSetNo").asInt()).isEqualTo(1);
        assertThat(done.path("actual").path("weightKg").decimalValue())
                .isEqualByComparingTo("57.5");
        assertThat(done.path("actual").path("reps").asInt()).isEqualTo(7);
        assertThat(done.path("actual").path("durationSeconds").isNull()).isTrue();
        assertThat(OffsetDateTime.parse(done.path("completedAt").asText()))
                .isEqualTo(OffsetDateTime.parse("2025-03-21T18:10:00+09:00"));
        assertThat(partial.path("sets").get(1).path("actual").isNull()).isTrue();
        JsonNode added = performed.get(2);
        assertThat(added.path("originStartOrder").isNull()).isTrue();
        assertThat(added.path("recordType").asText()).isEqualTo("DURATION");
        assertThat(added.path("sets").get(0).path("actual").path("durationSeconds").asInt())
                .isEqualTo(30);
        assertThat(added.path("sets").get(0).path("actual").path("weightKg").isNull()).isTrue();
    }

    @Test
    void detailReturnsFreeWorkoutWithEmptyStart() throws Exception {
        LocalDateTime start = DAY.atTime(7, 0);
        long id = store(A, free(start, start.plusMinutes(40))).id();
        JsonNode detail = data(call(get(BASE + "/" + id), A).andExpect(status().isOk()));
        assertThat(detail.path("startExercises").isArray()).isTrue();
        assertThat(detail.path("startExercises").isEmpty()).isTrue();
        assertThat(detail.path("performedExercises").size()).isEqualTo(1);
        for (String field : List.of("routineId", "routineName", "scheduleId", "scheduledDate")) {
            assertThat(detail.has(field) && detail.path(field).isNull()).as(field).isTrue();
        }
    }

    @Test
    void detailHidesMissingOtherAndDeleted() throws Exception {
        LocalDateTime start = DAY.atTime(9, 0);
        long other = store(B, free(start, start.plusHours(1))).id();
        Saved deleted = store(A, free(start, start.plusHours(1)));
        sessions.delete(A, deleted.uuid());
        for (long id : new long[] {Long.MAX_VALUE, other, deleted.id()}) {
            error(call(get(BASE + "/" + id), A), 404, "WORKOUT_SESSION_NOT_FOUND");
        }
    }

    @Test
    void rejectsMalformedSessionId() throws Exception {
        error(call(get(BASE + "/abc"), A), 400, "INVALID_INPUT");
    }

    @Test
    void deletedSessionStaysBlockedForReupload() throws Exception {
        LocalDateTime start = DAY.atTime(9, 0);
        Saved saved = store(A, free(start, start.plusHours(1)));
        sessions.delete(A, saved.uuid());
        assertThat(sessions.store(A, saved.uuid(), saved.data()).status())
                .isEqualTo(WorkoutSessionStoreResult.Status.DELETED);
        assertThat(data(list(A, DAY, DAY)).path("items").isEmpty()).isTrue();
        error(call(get(BASE + "/" + saved.id()), A), 404, "WORKOUT_SESSION_NOT_FOUND");
    }

    @Test
    void noDeleteOperationIsExposed() throws Exception {
        LocalDateTime start = DAY.atTime(9, 0);
        long id = store(A, free(start, start.plusHours(1))).id();
        error(call(delete(BASE + "/" + id), A), 405, "METHOD_NOT_ALLOWED");
        call(get(BASE + "/" + id), A).andExpect(status().isOk());
    }

    @Test
    void requiresAuthenticationForEveryOperation() throws Exception {
        for (MockHttpServletRequestBuilder request : operations()) {
            error(mvc.perform(request), 401, "UNAUTHORIZED");
        }
    }

    @Test
    void blocksNotOnboardedMembers() throws Exception {
        given(onboarding.isOnboarded(A)).willReturn(false);
        for (MockHttpServletRequestBuilder request : operations()) {
            error(mvc.perform(auth(request, A)), 403, "MEMBER_NOT_ONBOARDED");
        }
    }

    @Test
    void apiDocsDescribeRecordOperations() throws Exception {
        JsonNode root = json(mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()));
        assertRecordOperations(root);
        JsonNode collection = root.path("paths").path(BASE);
        JsonNode resource = root.path("paths").path(BASE + "/{sessionId}");
        Object[][] operations = {
            {collection.path("get"), "400,401,403", List.of("from", "to")},
            {resource.path("get"), "400,401,403,404", List.of("sessionId")}
        };
        for (Object[] operation : operations) {
            JsonNode op = (JsonNode) operation[0];
            assertThat(op.path("responses").path("200").path("content").has("application/json"))
                    .isTrue();
            for (String code : ((String) operation[1]).split(",")) {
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
            }
            List<String> params =
                    StreamSupport.stream(op.path("parameters").spliterator(), false)
                            .peek(p -> assertThat(p.path("required").asBoolean()).isTrue())
                            .map(p -> p.path("name").asText())
                            .toList();
            assertThat(params).containsExactlyInAnyOrderElementsOf((List<String>) operation[2]);
        }
        assertThat(collection.path("get").path("description").asText())
                .contains("페이징", "366", "종료");
        assertThat(resource.has("delete")).isFalse();

        JsonNode schemas = root.path("components").path("schemas");
        JsonNode summary = schemas.path("WorkoutRecordSummaryResponse");
        assertThat(strings(summary.path("required")))
                .containsExactlyInAnyOrder(
                        "id",
                        "clientUuid",
                        "routineId",
                        "routineName",
                        "scheduledDate",
                        "startedAt",
                        "endedAt",
                        "exerciseCount",
                        "newRecordExercises");
        assertNullable(summary, List.of("routineId", "routineName", "scheduledDate"));
        // 플랜 S15P31E101-643 T7. 새 PR 종목 칸은 배열이고 항목의 네 칸은 모두 필수다
        assertThat(summary.path("properties").path("newRecordExercises").path("type").asText())
                .isEqualTo("array");
        assertThat(strings(schemas.path("NewRecordExerciseResponse").path("required")))
                .containsExactlyInAnyOrder("exerciseId", "exerciseName", "reps", "weightKg");
        assertThat(summary.path("properties").has("memberId")).isFalse();
        JsonNode detail = schemas.path("WorkoutRecordDetailResponse");
        assertNullable(detail, List.of("routineId", "routineName", "scheduleId", "scheduledDate"));
        assertThat(detail.path("properties").has("memberId")).isFalse();
        JsonNode exercise = schemas.path("WorkoutRecordExerciseResponse");
        assertNullable(exercise, List.of("originStartOrder"));
        assertThat(strings(exercise.path("properties").path("recordType").path("enum")))
                .containsExactlyInAnyOrder("WEIGHT_REPS", "REPS", "DURATION");
        assertThat(exercise.path("properties").path("weightType").path("enum").isEmpty()).isFalse();
        JsonNode set = schemas.path("WorkoutRecordSetResponse");
        assertNullable(set, List.of("originStartSetNo", "completedAt"));
        assertThat(strings(set.path("properties").path("status").path("enum")))
                .containsExactlyInAnyOrder("PENDING", "COMPLETED", "SKIPPED");
        assertNullable(
                schemas.path("WorkoutRecordValuesResponse"),
                List.of("weightKg", "reps", "durationSeconds"));
        assertThat(strings(schemas.path("WorkoutRecordListResponse").path("required")))
                .containsExactly("items");
    }

    @Test
    void storedContractDescribesRecordOperations() throws Exception {
        assertRecordOperations(
                JsonMapper.builder()
                        .build()
                        .readTree(Files.readString(Path.of("../contracts/openapi.json"))));
    }

    private static void assertRecordOperations(JsonNode root) {
        // 리뷰 A: nullable 객체 참조는 "참조 또는 null"이고 null이 아닌 참조는 그대로 $ref다.
        JsonNode set = root.path("components").path("schemas").path("WorkoutRecordSetResponse");
        JsonNode actual = set.path("properties").path("actual");
        assertThat(actual.has("$ref") || actual.has("type")).as("actual top level").isFalse();
        assertThat(
                        StreamSupport.stream(actual.path("anyOf").spliterator(), false)
                                .map(
                                        n ->
                                                n.has("$ref")
                                                        ? n.path("$ref").asText()
                                                        : n.path("type").asText())
                                .toList())
                .containsExactlyInAnyOrder(
                        "#/components/schemas/WorkoutRecordValuesResponse", "null");
        assertThat(set.path("properties").path("target").path("$ref").asText())
                .isEqualTo("#/components/schemas/WorkoutRecordValuesResponse");
        assertThat(set.path("properties").path("target").has("type")).isFalse();
        assertThat(root.path("paths").path(BASE).path("get").path("operationId").asText())
                .isEqualTo("listWorkoutSessions");
        assertThat(
                        root.path("paths")
                                .path(BASE + "/{sessionId}")
                                .path("get")
                                .path("operationId")
                                .asText())
                .isEqualTo("getWorkoutSession");
        // S15P31E101-384: 종목별 최근 수행 기록 operation과 응답 스키마
        JsonNode recent = root.path("paths").path(BASE + "/recent-sets").path("get");
        assertThat(recent.path("operationId").asText()).isEqualTo("getRecentWorkoutSets");
        assertThat(
                        StreamSupport.stream(recent.path("parameters").spliterator(), false)
                                .map(p -> p.path("name").asText())
                                .toList())
                .containsExactly("exerciseIds");
        // 리뷰 A: 계약의 길이 제한이 서버 검증(1-50개)과 같다
        JsonNode exerciseIds = recent.path("parameters").get(0).path("schema");
        assertThat(exerciseIds.path("minItems").asInt()).isEqualTo(1);
        assertThat(exerciseIds.path("maxItems").asInt()).isEqualTo(50);
        JsonNode item = root.path("components").path("schemas").path("WorkoutRecentSetResponse");
        assertThat(strings(item.path("required")))
                .containsExactlyInAnyOrder(
                        "sessionId", "clientUuid", "startedAt", "endedAt", "exercise");
        assertThat(item.path("properties").path("exercise").path("$ref").asText())
                .isEqualTo("#/components/schemas/WorkoutRecordExerciseResponse");
    }

    /** 종목의 ID·이름·순번·대응 순번과 세트 순번이 저장 입력과 순서대로 같다(리뷰 C). */
    private static void assertComposition(
            JsonNode actual, List<WorkoutRecordData.ExerciseData> expected) {
        assertThat(actual.size()).isEqualTo(expected.size());
        for (int i = 0; i < expected.size(); i++) {
            JsonNode exercise = actual.get(i);
            WorkoutRecordData.ExerciseData input = expected.get(i);
            assertThat(exercise.path("sortOrder").asInt()).isEqualTo(input.sortOrder());
            assertThat(exercise.path("exerciseId").asLong()).isEqualTo(input.exerciseId());
            assertThat(exercise.path("exerciseName").asText()).isEqualTo(input.exerciseName());
            assertThat(
                            exercise.path("originStartOrder").isNull()
                                    ? null
                                    : exercise.path("originStartOrder").asInt())
                    .isEqualTo(input.originStartOrder());
            JsonNode sets = exercise.path("sets");
            assertThat(sets.size()).isEqualTo(input.sets().size());
            for (int j = 0; j < input.sets().size(); j++) {
                JsonNode set = sets.get(j);
                assertThat(set.path("setNo").asInt()).isEqualTo(input.sets().get(j).setNo());
                assertThat(
                                set.path("originStartSetNo").isNull()
                                        ? null
                                        : set.path("originStartSetNo").asInt())
                        .isEqualTo(input.sets().get(j).originStartSetNo());
            }
        }
    }

    private static void assertNullable(JsonNode schema, List<String> fields) {
        for (String field : fields) {
            JsonNode property = schema.path("properties").path(field);
            assertThat(
                            strings(property.path("type")).contains("null")
                                    || StreamSupport.stream(
                                                    property.path("oneOf").spliterator(), false)
                                            .anyMatch(n -> "null".equals(n.path("type").asText())))
                    .as(field)
                    .isTrue();
        }
    }

    // S15P31E101-384 종목별 최근 수행 기록. 플랜 T1-T9.

    @Test
    void recentSetsReturnsLatestPerExercise() throws Exception {
        LocalDateTime old = DAY.atTime(9, 0);
        LocalDateTime recent = DAY.plusDays(1).atTime(9, 0);
        store(A, performed(old, perf(1, exerciseId, false, done(1, "50", old))));
        Saved latest =
                store(
                        A,
                        performed(
                                recent,
                                perf(1, exerciseId, false, done(1, "60", recent), skip(2)),
                                perf(2, otherExerciseId, false, done(1, "10", recent))));
        Saved otherOld =
                store(
                        A,
                        performed(
                                old.minusDays(1),
                                perf(1, otherExerciseId, false, done(1, "5", old.minusDays(1)))));
        JsonNode items = recent(A, otherExerciseId + "," + exerciseId).path("items");
        assertThat(items.size()).isEqualTo(2);
        JsonNode other = items.get(0);
        assertThat(other.path("exercise").path("exerciseId").asLong()).isEqualTo(otherExerciseId);
        assertThat(other.path("sessionId").asLong()).isEqualTo(latest.id());
        assertThat(otherOld.id()).isNotEqualTo(latest.id());
        JsonNode bench = items.get(1);
        assertThat(fieldNames(bench))
                .containsExactlyInAnyOrder(
                        "sessionId", "clientUuid", "startedAt", "endedAt", "exercise");
        assertThat(bench.path("sessionId").asLong()).isEqualTo(latest.id());
        assertThat(bench.path("clientUuid").asText()).isEqualTo(latest.uuid().toString());
        assertThat(OffsetDateTime.parse(bench.path("startedAt").asText()))
                .isEqualTo(recent.atOffset(java.time.ZoneOffset.ofHours(9)));
        assertThat(bench.path("endedAt").asText()).endsWith("+09:00");
        JsonNode sets = bench.path("exercise").path("sets");
        assertThat(sets.size()).isEqualTo(2);
        assertThat(sets.get(0).path("status").asText()).isEqualTo("COMPLETED");
        assertThat(sets.get(0).path("actual").path("weightKg").decimalValue())
                .isEqualByComparingTo("60");
        assertThat(sets.get(1).path("status").asText()).isEqualTo("SKIPPED");
        assertThat(sets.get(1).path("target").path("reps").asInt()).isEqualTo(8);
    }

    // 리뷰 B: 종목마다 서로 다른 세션을 고른다
    @Test
    void recentSetsPicksDifferentSessionPerExercise() throws Exception {
        LocalDateTime old = DAY.atTime(9, 0);
        LocalDateTime recent = DAY.plusDays(1).atTime(9, 0);
        Saved olderY =
                store(A, performed(old, perf(1, otherExerciseId, false, done(1, "15", old))));
        Saved newerX =
                store(A, performed(recent, perf(1, exerciseId, false, done(1, "70", recent))));
        JsonNode items = recent(A, otherExerciseId + "," + exerciseId).path("items");
        assertThat(items.size()).isEqualTo(2);
        JsonNode y = items.get(0);
        assertThat(y.path("exercise").path("exerciseId").asLong()).isEqualTo(otherExerciseId);
        assertThat(y.path("sessionId").asLong()).isEqualTo(olderY.id());
        assertThat(
                        y.path("exercise")
                                .path("sets")
                                .get(0)
                                .path("actual")
                                .path("weightKg")
                                .decimalValue())
                .isEqualByComparingTo("15");
        JsonNode x = items.get(1);
        assertThat(x.path("exercise").path("exerciseId").asLong()).isEqualTo(exerciseId);
        assertThat(x.path("sessionId").asLong()).isEqualTo(newerX.id());
        assertThat(
                        x.path("exercise")
                                .path("sets")
                                .get(0)
                                .path("actual")
                                .path("weightKg")
                                .decimalValue())
                .isEqualByComparingTo("70");
    }

    @Test
    void recentSetsOmitsExerciseWithoutRecord() throws Exception {
        LocalDateTime start = DAY.atTime(9, 0);
        store(A, performed(start, perf(1, exerciseId, false, done(1, "60", start))));
        JsonNode items = recent(A, exerciseId + "," + otherExerciseId).path("items");
        assertThat(items.size()).isEqualTo(1);
        assertThat(items.get(0).path("exercise").path("exerciseId").asLong()).isEqualTo(exerciseId);
        JsonNode none = recent(A, String.valueOf(otherExerciseId)).path("items");
        assertThat(none.isArray() && none.isEmpty()).isTrue();
    }

    @Test
    void recentSetsExcludesOtherMemberAndDeleted() throws Exception {
        LocalDateTime start = DAY.atTime(9, 0);
        Saved kept = store(A, performed(start, perf(1, exerciseId, false, done(1, "60", start))));
        Saved deleted =
                store(
                        A,
                        performed(
                                start.plusDays(1),
                                perf(1, exerciseId, false, done(1, "70", start.plusDays(1)))));
        store(
                B,
                performed(
                        start.plusDays(2),
                        perf(1, exerciseId, false, done(1, "80", start.plusDays(2)))));
        sessions.delete(A, deleted.uuid());
        JsonNode items = recent(A, String.valueOf(exerciseId)).path("items");
        assertThat(items.size()).isEqualTo(1);
        assertThat(items.get(0).path("sessionId").asLong()).isEqualTo(kept.id());
    }

    @Test
    void recentSetsOrdersByStartTime() throws Exception {
        LocalDateTime p = DAY.atTime(10, 0);
        LocalDateTime q = DAY.atTime(11, 0);
        store(
                A,
                new WorkoutRecordData(
                        null,
                        null,
                        null,
                        null,
                        p,
                        p.plusHours(3),
                        List.of(),
                        List.of(perf(1, exerciseId, false, done(1, "60", p)))));
        Saved later =
                store(
                        A,
                        new WorkoutRecordData(
                                null,
                                null,
                                null,
                                null,
                                q,
                                q.plusHours(1),
                                List.of(),
                                List.of(perf(1, exerciseId, false, done(1, "70", q)))));
        Saved tie = store(A, performed(q, perf(1, exerciseId, false, done(1, "80", q))));
        assertThat(tie.id()).isGreaterThan(later.id());
        assertThat(
                        recent(A, String.valueOf(exerciseId))
                                .path("items")
                                .get(0)
                                .path("sessionId")
                                .asLong())
                .isEqualTo(tie.id());
        sessions.delete(A, tie.uuid());
        assertThat(
                        recent(A, String.valueOf(exerciseId))
                                .path("items")
                                .get(0)
                                .path("sessionId")
                                .asLong())
                .isEqualTo(later.id());
    }

    @Test
    void recentSetsSkipsExerciseWithoutCompletedSet() throws Exception {
        LocalDateTime old = DAY.atTime(9, 0);
        LocalDateTime recent = DAY.plusDays(1).atTime(9, 0);
        Saved kept = store(A, performed(old, perf(1, exerciseId, false, done(1, "60", old))));
        store(
                A,
                new WorkoutRecordData(
                        null,
                        null,
                        null,
                        null,
                        recent,
                        recent.plusHours(1),
                        List.of(perf(1, exerciseId, false, pending(1, weight("90", 8)))),
                        List.of(
                                perf(1, exerciseId, true, skip(1)),
                                perf(2, otherExerciseId, false, done(1, "10", recent)))));
        JsonNode items = recent(A, String.valueOf(exerciseId)).path("items");
        assertThat(items.get(0).path("sessionId").asLong()).isEqualTo(kept.id());
    }

    @Test
    void recentSetsPicksFirstOrderInSession() throws Exception {
        LocalDateTime start = DAY.atTime(9, 0);
        store(
                A,
                performed(
                        start,
                        perf(1, exerciseId, true, skip(1)),
                        perf(2, exerciseId, false, done(1, "70", start)),
                        perf(3, exerciseId, false, done(1, "80", start))));
        JsonNode exercise =
                recent(A, String.valueOf(exerciseId)).path("items").get(0).path("exercise");
        assertThat(exercise.path("sortOrder").asInt()).isEqualTo(2);
    }

    @Test
    void recentSetsRejectsInvalidIds() throws Exception {
        error(call(get(BASE + "/recent-sets"), A), 400, "INVALID_INPUT");
        error(call(get(BASE + "/recent-sets").param("exerciseIds", ""), A), 400, "INVALID_INPUT");
        error(call(get(BASE + "/recent-sets").param("exerciseIds", "a"), A), 400, "INVALID_INPUT");
        String fifty =
                String.join(
                        ",",
                        java.util.stream.LongStream.rangeClosed(1, 50)
                                .mapToObj(String::valueOf)
                                .toList());
        error(
                call(get(BASE + "/recent-sets").param("exerciseIds", fifty + ",51"), A),
                400,
                "INVALID_INPUT");
        call(get(BASE + "/recent-sets").param("exerciseIds", fifty), A).andExpect(status().isOk());
    }

    @Test
    void recentSetsDeduplicatesIds() throws Exception {
        LocalDateTime start = DAY.atTime(9, 0);
        store(A, performed(start, perf(1, exerciseId, false, done(1, "60", start))));
        call(
                        get(BASE + "/recent-sets")
                                .param("exerciseIds", String.valueOf(exerciseId))
                                .param("exerciseIds", String.valueOf(exerciseId)),
                        A)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.items.length()").value(1));
        assertThat(recent(A, exerciseId + "," + exerciseId).path("items").size()).isEqualTo(1);
    }

    private static WorkoutRecordData.SetData skip(int no) {
        return new WorkoutRecordData.SetData(
                no, null, weight("60", 8), null, WorkoutRecordSetStatus.SKIPPED, null);
    }

    private JsonNode recent(long member, String exerciseIds) throws Exception {
        return data(call(get(BASE + "/recent-sets").param("exerciseIds", exerciseIds), member));
    }

    /** 시작 구성 없는 한 시간짜리 자유 운동. */
    private static WorkoutRecordData performed(
            LocalDateTime start, WorkoutRecordData.ExerciseData... exercises) {
        return new WorkoutRecordData(
                null, null, null, null, start, start.plusHours(1), List.of(), List.of(exercises));
    }

    private static WorkoutRecordData.ExerciseData perf(
            int order, long exercise, boolean skipped, WorkoutRecordData.SetData... sets) {
        return new WorkoutRecordData.ExerciseData(
                order,
                null,
                exercise,
                "종목" + order,
                ExerciseRecordType.WEIGHT_REPS,
                ExerciseWeightType.EXTERNAL,
                90,
                skipped,
                List.of(sets));
    }

    private static WorkoutRecordData.SetData set(int no, String kg, int reps, LocalDateTime start) {
        return new WorkoutRecordData.SetData(
                no,
                null,
                weight(kg, reps),
                weight(kg, reps),
                WorkoutRecordSetStatus.COMPLETED,
                start.plusMinutes(10));
    }

    private static WorkoutRecordData.SetData done(int no, String kg, LocalDateTime start) {
        return new WorkoutRecordData.SetData(
                no,
                null,
                weight(kg, 8),
                weight(kg, 8),
                WorkoutRecordSetStatus.COMPLETED,
                start.plusMinutes(10));
    }

    private List<MockHttpServletRequestBuilder> operations() {
        return List.of(
                get(BASE).param("from", DAY.toString()).param("to", DAY.toString()),
                get(BASE + "/1"),
                get(BASE + "/recent-sets").param("exerciseIds", "1"));
    }

    private Saved store(long member, WorkoutRecordData data) {
        UUID uuid = UUID.randomUUID();
        WorkoutSessionStoreResult result = sessions.store(member, uuid, data);
        assertThat(result.status()).isEqualTo(WorkoutSessionStoreResult.Status.CREATED);
        return new Saved(result.sessionId(), uuid, data);
    }

    private WorkoutRecordData free(LocalDateTime start, LocalDateTime end) {
        return new WorkoutRecordData(
                null, null, null, null, start, end, List.of(), List.of(done(end)));
    }

    /** 루틴(삭제되어 없는 ID여도 이름 사본은 남는다)과 일정 출처를 가진 기록. */
    private WorkoutRecordData sourced(
            LocalDateTime start, LocalDateTime end, Long scheduleId, LocalDate scheduledDate) {
        return new WorkoutRecordData(
                98765L, scheduleId, scheduledDate, "상체", start, end, List.of(), List.of(done(end)));
    }

    private WorkoutRecordData.ExerciseData done(LocalDateTime completedAt) {
        return exercise(
                1,
                null,
                ExerciseRecordType.WEIGHT_REPS,
                ExerciseWeightType.EXTERNAL,
                false,
                List.of(
                        new WorkoutRecordData.SetData(
                                1,
                                null,
                                weight("60", 8),
                                weight("60", 8),
                                WorkoutRecordSetStatus.COMPLETED,
                                completedAt)));
    }

    private WorkoutRecordData.ExerciseData exercise(
            int order,
            Integer origin,
            ExerciseRecordType recordType,
            ExerciseWeightType weightType,
            boolean skipped,
            List<WorkoutRecordData.SetData> sets) {
        return new WorkoutRecordData.ExerciseData(
                order,
                origin,
                order % 2 == 0 ? otherExerciseId : exerciseId,
                "종목" + order,
                recordType,
                weightType,
                90,
                skipped,
                sets);
    }

    private static WorkoutRecordData.SetData pending(int no, WorkoutRecordValues target) {
        return new WorkoutRecordData.SetData(
                no, null, target, null, WorkoutRecordSetStatus.PENDING, null);
    }

    private static WorkoutRecordData.SetData skippedSet(
            int no, int origin, WorkoutRecordValues target) {
        return new WorkoutRecordData.SetData(
                no, origin, target, null, WorkoutRecordSetStatus.SKIPPED, null);
    }

    private static WorkoutRecordValues weight(String kg, int reps) {
        return new WorkoutRecordValues(new BigDecimal(kg), reps, null);
    }

    private static WorkoutRecordValues reps(int reps) {
        return new WorkoutRecordValues(null, reps, null);
    }

    private ResultActions list(long member, LocalDate from, LocalDate to) throws Exception {
        return call(get(BASE).param("from", from.toString()).param("to", to.toString()), member);
    }

    private MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder request, long member) {
        return request.header(
                HttpHeaders.AUTHORIZATION,
                "Bearer "
                        + tokens.createAccessToken(
                                new AuthenticatedMember(member, MemberRole.USER),
                                UUID.randomUUID().toString()));
    }

    private ResultActions call(MockHttpServletRequestBuilder request, long member)
            throws Exception {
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
        return json(result.andExpect(status().isOk())).path("data");
    }

    private static List<Long> ids(JsonNode items) {
        return StreamSupport.stream(items.spliterator(), false)
                .map(i -> i.path("id").asLong())
                .toList();
    }

    private static List<String> fieldNames(JsonNode node) {
        return node.propertyNames().stream().toList();
    }

    private static List<String> strings(JsonNode array) {
        return StreamSupport.stream(array.spliterator(), false).map(JsonNode::asText).toList();
    }
}

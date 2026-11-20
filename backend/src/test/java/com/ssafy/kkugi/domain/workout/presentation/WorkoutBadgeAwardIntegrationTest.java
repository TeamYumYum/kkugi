package com.ssafy.kkugi.domain.workout.presentation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.ssafy.kkugi.domain.growth.application.BadgeNotifier;
import com.ssafy.kkugi.domain.growth.application.FirstRecordBadgeAwarder;
import com.ssafy.kkugi.domain.growth.application.FirstRecordBadgeQuery;
import com.ssafy.kkugi.domain.growth.application.GrowthRecorder;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.domain.workout.model.BodyPart;
import com.ssafy.kkugi.domain.workout.model.Equipment;
import com.ssafy.kkugi.domain.workout.model.Exercise;
import com.ssafy.kkugi.domain.workout.model.ExerciseRecordType;
import com.ssafy.kkugi.domain.workout.model.ExerciseRecordingPolicy;
import com.ssafy.kkugi.domain.workout.model.ExerciseRepository;
import com.ssafy.kkugi.domain.workout.model.ExerciseWeightType;
import com.ssafy.kkugi.global.event.EventExecutorIdle;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.JwtTokenService;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

/**
 * 플랜 S15P31E101-790 T7c(운동 쪽)·T8(응답 부분)·T21·T22. 운동 기록을 올리면 업로드 응답에 이 기록으로 받은 첫 기록 뱃지가 담기는지 실제 지급기,
 * 실제 조회, 실제 Growth 이벤트 핸들러로 끝까지 본다.
 *
 * <p>{@code WorkoutSessionControllerTest}는 지급기와 획득 조회를 가짜로 바꿔 응답에 값이 실리는지만 본다. 핸들러가 누적 뱃지를 지급하는지는
 * {@code WorkoutRecordBadgeAwardTest}가, Coaching 수신은 {@code WorkoutSessionCompletedDeliveryTest}가
 * 본다.
 *
 * <p>저장이 실제로 커밋되도록 테스트 메서드를 트랜잭션으로 감싸지 않고 앞뒤로 자기 행만 지운다. Growth 이벤트 핸들러가 커밋 뒤에 다른 스레드에서 지급하므로, 행을
 * 지우기 전에 이벤트 실행기가 빌 때까지 기다린다.
 */
@SpringBootTest
@AutoConfigureMockMvc
class WorkoutBadgeAwardIntegrationTest {
    private static final long MEMBER = 790_401L;
    private static final String EXERCISE_SOURCE = "t790-401";
    private static final String WORKOUT_FIRST = "WORKOUT_FIRST_RECORD";

    /** 이 테스트만의 누적 단계다. 끝나면 지운다. 정의를 남기면 뱃지 수를 세는 다른 테스트가 흔들린다 */
    private static final String VOLUME_1000 = "WORKOUT_VOLUME_T790_401";

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    @Autowired private MockMvc mockMvc;
    @Autowired private JwtTokenService jwtTokenService;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ExerciseRepository catalog;
    @Autowired private ThreadPoolTaskExecutor eventExecutor;
    @MockitoBean private MemberOnboardingStatus onboardingStatus;
    @MockitoBean private BadgeNotifier badgeNotifier;
    @MockitoSpyBean private FirstRecordBadgeAwarder firstRecordBadgeAwarder;
    @MockitoSpyBean private FirstRecordBadgeQuery firstRecordBadgeQuery;
    @MockitoSpyBean private GrowthRecorder recorder;

    private long exerciseId;

    @BeforeEach
    void setUp() {
        clean();
        given(onboardingStatus.isOnboarded(anyLong())).willReturn(true);
        seed(WORKOUT_FIRST, "첫 운동", "FIRST_RECORD", 1);
        seed(VOLUME_1000, "볼륨 1,000kg 시험", "VOLUME_KG", 1000);
        exerciseId =
                catalog.saveAndFlush(
                                new Exercise(
                                        EXERCISE_SOURCE,
                                        EXERCISE_SOURCE,
                                        EXERCISE_SOURCE,
                                        BodyPart.CHEST,
                                        Equipment.BARBELL,
                                        true,
                                        new ExerciseRecordingPolicy(
                                                ExerciseRecordType.WEIGHT_REPS,
                                                ExerciseWeightType.EXTERNAL)))
                        .getId();
    }

    @AfterEach
    void clean() {
        // 남은 전달이 정리 뒤에 행을 다시 만들지 않게 실행기가 빌 때까지 기다린다
        EventExecutorIdle.waitFor(eventExecutor);
        jdbc.update("delete from member_badge where member_id = ?", MEMBER);
        jdbc.update("delete from growth_member_lock where member_id = ?", MEMBER);
        jdbc.update("delete from personal_record where member_id = ?", MEMBER);
        jdbc.update(
                "delete from workout_record_set where record_exercise_id in (select e.id"
                        + " from workout_record_exercise e join workout_record r on r.id ="
                        + " e.record_id join workout_session s on s.id = r.session_id"
                        + " where s.member_id = ?)",
                MEMBER);
        jdbc.update(
                "delete from workout_record_exercise where record_id in (select r.id from"
                        + " workout_record r join workout_session s on s.id = r.session_id"
                        + " where s.member_id = ?)",
                MEMBER);
        jdbc.update(
                "delete from workout_record where session_id in (select id from"
                        + " workout_session where member_id = ?)",
                MEMBER);
        jdbc.update("delete from workout_session where member_id = ?", MEMBER);
        jdbc.update("delete from exercise where source_id = ?", EXERCISE_SOURCE);
        jdbc.update(
                "delete from event_publication where payload like ?",
                "%\"memberId\":" + MEMBER + "%");
        jdbc.update(
                "delete from member_badge where badge_id in (select id from badge where code = ?)",
                VOLUME_1000);
        jdbc.update("delete from badge where code = ?", VOLUME_1000);
    }

    // T8(응답 부분). 첫 운동 업로드로 누적 볼륨 1,000kg을 넘기면 201이고 newBadges에는 첫 운동 뱃지만 있다.
    // 1,000kg 뱃지는 Growth 이벤트 핸들러가 지급하므로 응답에는 없고 획득 행에만 있다
    @Test
    void 첫_운동으로_누적_볼륨_단계를_넘겨도_응답에는_첫_운동_뱃지만_담긴다() throws Exception {
        // 100kg을 10회 한 세트이므로 볼륨은 1,000kg이다
        upload(freeWorkout(UUID.randomUUID(), 100, 10))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.totalVolumeKg").value(1000))
                .andExpect(jsonPath("$.data.newBadges.length()").value(1))
                .andExpect(jsonPath("$.data.newBadges[0].code").value(WORKOUT_FIRST))
                .andExpect(jsonPath("$.data.newBadges[0].earnedAt").isNotEmpty());
        awaitHandlers();

        assertThat(earnedCodes()).containsExactlyInAnyOrder(WORKOUT_FIRST, VOLUME_1000);
    }

    // T7c의 운동 쪽(리뷰 U2). 지급기는 실제 것을 쓰고, 요청 처리 스레드에서 부른 지급 저장만 실패한다.
    // 지급기가 그 실패를 컨트롤러에 알리므로 응답은 201·빈 목록이고 획득 조회를 부르지 않는다.
    // Growth 이벤트 핸들러가 결국 첫 운동 뱃지를 지급한다
    @Test
    void 요청_처리_스레드의_지급_저장만_실패하면_빈_목록이고_핸들러가_지급한다() throws Exception {
        CountDownLatch requestThreadFailed = new CountDownLatch(1);
        doAnswer(
                        invocation -> {
                            if (!Thread.currentThread().getName().startsWith("event-")) {
                                requestThreadFailed.countDown();
                                throw new IllegalStateException("요청 처리 스레드의 지급 저장 실패");
                            }
                            // 핸들러가 먼저 지급하면 요청 처리 스레드는 줄 것이 없어 지급 저장을 부르지 않는다.
                            // 그래서 핸들러는 요청 처리 스레드가 실패한 뒤에 지급한다
                            requestThreadFailed.await(10, TimeUnit.SECONDS);
                            return invocation.callRealMethod();
                        })
                .when(recorder)
                .award(anyLong(), any(), any());

        upload(freeWorkout(UUID.randomUUID(), 50, 5))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.newBadges.length()").value(0));
        awaitHandlers();

        // 요청 처리 스레드가 실제로 지급 저장까지 갔다가 실패했다
        assertThat(requestThreadFailed.getCount()).isZero();
        verify(firstRecordBadgeQuery, never()).earnedSince(anyLong(), anyString(), any());
        assertThat(earnedRowIds(WORKOUT_FIRST)).hasSize(1);
    }

    // T21. Growth 이벤트 핸들러가 먼저 첫 운동 뱃지를 지급한 뒤에 요청 처리 스레드가 지급을 시도해도
    // 201 응답의 newBadges에 그 뱃지가 있고, 요청 처리 스레드는 새로 지급하지 않는다
    @Test
    void 핸들러가_먼저_지급해도_응답에_첫_운동_뱃지가_담긴다() throws Exception {
        AtomicReference<List<Long>> rowsBeforeRequestThread = new AtomicReference<>();
        doAnswer(
                        invocation -> {
                            // 저장이 커밋된 뒤다. 핸들러가 지급을 끝낼 때까지 기다린 다음에 실제 지급을 시도한다
                            EventExecutorIdle.waitFor(eventExecutor);
                            assertThat(earnedCodes()).contains(WORKOUT_FIRST);
                            rowsBeforeRequestThread.set(earnedRowIds(WORKOUT_FIRST));
                            return invocation.callRealMethod();
                        })
                .when(firstRecordBadgeAwarder)
                .award(anyLong(), anyString());

        upload(freeWorkout(UUID.randomUUID(), 50, 5))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.newBadges.length()").value(1))
                .andExpect(jsonPath("$.data.newBadges[0].code").value(WORKOUT_FIRST));

        // 지급기는 지급한 뱃지를 돌려주지 않는다. 요청 처리 스레드의 시도 앞뒤로 획득 행이 같은지로 본다
        assertThat(rowsBeforeRequestThread.get()).hasSize(1);
        assertThat(earnedRowIds(WORKOUT_FIRST)).isEqualTo(rowsBeforeRequestThread.get());
    }

    // T22. 첫 운동 뱃지가 커밋된 상태에서 같은 clientUuid로 다시 올리면 200이고 newBadges에 첫 운동 뱃지가 있다.
    // 새로 지급하지 않으므로 획득 행은 그대로다
    @Test
    void 같은_clientUuid로_다시_올려도_첫_운동_뱃지를_돌려준다() throws Exception {
        var body = freeWorkout(UUID.randomUUID(), 50, 5);
        upload(body)
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.newBadges[0].code").value(WORKOUT_FIRST));
        awaitHandlers();
        List<Long> earnedRowIds = earnedRowIds(WORKOUT_FIRST);
        assertThat(earnedRowIds).hasSize(1);

        upload(body)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.newBadges.length()").value(1))
                .andExpect(jsonPath("$.data.newBadges[0].code").value(WORKOUT_FIRST));
        awaitHandlers();

        assertThat(earnedRowIds(WORKOUT_FIRST)).isEqualTo(earnedRowIds);
    }

    // 플랜 D5의 반대쪽. 첫 운동 뱃지를 이미 받은 회원이 다른 운동을 올리면 그 기록으로 받은 것이 아니므로 빈 목록이다
    @Test
    void 이미_받은_회원의_다음_운동에는_뱃지가_담기지_않는다() throws Exception {
        upload(freeWorkout(UUID.randomUUID(), 50, 5)).andExpect(status().isCreated());
        awaitHandlers();

        upload(freeWorkout(UUID.randomUUID(), 50, 5))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.newBadges.length()").value(0));

        assertThat(earnedRowIds(WORKOUT_FIRST)).hasSize(1);
    }

    private void awaitHandlers() {
        EventExecutorIdle.waitFor(eventExecutor);
    }

    private void seed(String code, String name, String kind, int threshold) {
        jdbc.update(
                "insert into badge (code, name, description, category, condition_kind, threshold,"
                        + " created_at, updated_at) select ?, ?, ?, 'WORKOUT', ?, ?,"
                        + " CURRENT_TIMESTAMP, CURRENT_TIMESTAMP where not exists (select 1 from"
                        + " badge where code = ?)",
                code,
                name,
                name,
                kind,
                threshold,
                code);
    }

    private List<String> earnedCodes() {
        return jdbc.queryForList(
                "select b.code from member_badge mb join badge b on b.id = mb.badge_id"
                        + " where mb.member_id = ? order by b.code",
                String.class,
                MEMBER);
    }

    private List<Long> earnedRowIds(String code) {
        return jdbc.queryForList(
                "select mb.id from member_badge mb join badge b on b.id = mb.badge_id"
                        + " where mb.member_id = ? and b.code = ? order by mb.id",
                Long.class,
                MEMBER,
                code);
    }

    private ResultActions upload(Map<String, Object> body) throws Exception {
        return mockMvc.perform(
                post("/api/v1/workout-sessions")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(MAPPER.writeValueAsString(body))
                        .header(
                                HttpHeaders.AUTHORIZATION,
                                "Bearer "
                                        + jwtTokenService.createAccessToken(
                                                new AuthenticatedMember(MEMBER, MemberRole.USER),
                                                UUID.randomUUID().toString())));
    }

    /** 출처 없는 자유 운동이다. 시작 구성이 비어 있고 완료한 세트 하나만 있다 */
    private Map<String, Object> freeWorkout(UUID uuid, int weightKg, int reps) {
        var set = new HashMap<String, Object>();
        set.put("setNo", 1);
        set.put("originStartSetNo", null);
        set.put("target", Map.of("weightKg", weightKg, "reps", reps));
        set.put("actual", Map.of("weightKg", weightKg, "reps", reps));
        set.put("status", "COMPLETED");
        set.put("completedAt", "2026-10-20T18:30:00+09:00");
        var exercise = new HashMap<String, Object>();
        exercise.put("sortOrder", 1);
        exercise.put("originStartOrder", null);
        exercise.put("exerciseId", exerciseId);
        exercise.put("exerciseName", "벤치프레스");
        exercise.put("recordType", "WEIGHT_REPS");
        exercise.put("weightType", "EXTERNAL");
        exercise.put("restSeconds", 90);
        exercise.put("skipped", false);
        exercise.put("sets", List.of(set));
        var body = new HashMap<String, Object>();
        body.put("clientUuid", uuid.toString());
        body.put("startedAt", "2026-10-20T18:00:00+09:00");
        body.put("endedAt", "2026-10-20T19:00:00+09:00");
        body.put("startExercises", List.of());
        body.put("performedExercises", List.of(exercise));
        return body;
    }
}

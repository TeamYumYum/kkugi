package com.ssafy.kkugi.domain.workout.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;

import com.ssafy.kkugi.domain.member.application.MemberProfileQueryService;
import com.ssafy.kkugi.domain.member.application.MemberProfileSnapshot;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommendationJobService.Job;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Experience;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Goal;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Recommendation;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.RecommendedExercise;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.RecommendedRoutine;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.SessionLength;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Style;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Survey;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJob;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJobStatus;
import com.ssafy.kkugi.domain.workout.model.Exercise;
import com.ssafy.kkugi.domain.workout.model.ExerciseRecordType;
import com.ssafy.kkugi.domain.workout.model.ExerciseRepository;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

/**
 * 플랜 S15P31E101-807의 등록부터 워커 완료까지와 T17을 MySQL 8.4에서 실제 워커로 본다. 진행 중 작업의 유일 키(생성 열)와 {@code SKIP
 * LOCKED} 집기는 H2가 운영과 같게 처리하지 않기 때문이다. AI 포트와 Member 프로필 조회만 대역이다.
 *
 * <p>Docker가 필요하므로 기본 빌드에서 빼고 {@code ./gradlew mysqlTest}로 돌린다.
 */
@Tag("mysql")
@Testcontainers
@SpringBootTest
@TestPropertySource(
        properties = {
            "spring.flyway.enabled=true",
            "spring.jpa.hibernate.ddl-auto=none",
            "kkugi.worker.ai-routine.enabled=true",
            "kkugi.worker.ai-routine.poll-interval=200ms",
            "kkugi.worker.ai-routine.shutdown-grace=1s"
        })
class AiRoutineRecommendationWorkerIT {

    @Container @ServiceConnection
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");

    private static final long A = 98_171L;
    private static final long B = 98_172L;
    private static final Duration WAIT = Duration.ofSeconds(15);
    private static final Survey SURVEY =
            new Survey(
                    3,
                    Style.ANY,
                    Goal.HEALTH,
                    null,
                    List.of(),
                    List.of(),
                    List.of(),
                    null,
                    SessionLength.FROM_45_TO_60,
                    Experience.NONE,
                    "무릎 수술을 했다");

    @Autowired AiRoutineRecommendationJobService jobs;
    @Autowired AiRoutineRecommendationService service;
    @Autowired AiRoutineRecommendationWorker worker;
    @Autowired ExerciseRepository catalog;
    @Autowired JdbcTemplate jdbc;
    @Autowired AiRoutinePassService passes;
    @Autowired PlatformTransactionManager transactionManager;
    @MockitoBean AiRoutineRecommender recommender;
    @MockitoBean MemberProfileQueryService profiles;

    private Recommendation recommendation;

    @BeforeEach
    void setUp() {
        given(profiles.findProfile(anyLong()))
                .willReturn(
                        Optional.of(
                                new MemberProfileSnapshot(
                                        "FEMALE",
                                        null,
                                        null,
                                        new BigDecimal("60.0"),
                                        "MAINTAIN",
                                        "MODERATE")));
        // 시드 카탈로그에서 횟수로 기록하는 제공 중 운동 하나를 쓴다
        Exercise exercise =
                catalog.findAllByActiveTrueOrderByIdAsc().stream()
                        .filter(
                                e ->
                                        e.getRecordingPolicy() != null
                                                && e.getRecordingPolicy().getRecordType()
                                                        != ExerciseRecordType.DURATION)
                        .findFirst()
                        .orElseThrow();
        recommendation =
                new Recommendation(
                        List.of(
                                new RecommendedRoutine(
                                        "전신",
                                        3,
                                        List.of(
                                                new RecommendedExercise(
                                                        exercise.getId(), 3, 10, null, 60)))),
                        "전신을 고르게 했다.",
                        false,
                        "test-model");
        given(recommender.recommend(any())).willReturn(Optional.of(recommendation));
    }

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from ai_routine_pass_entry where member_id in (?, ?)", A, B);
        jdbc.update("delete from ai_routine_pass where member_id in (?, ?)", A, B);
        jdbc.update("delete from ai_routine_recommendation_job where member_id in (?, ?)", A, B);
        jdbc.update("delete from ai_routine_recommendation where member_id in (?, ?)", A, B);
    }

    @Test
    void 등록하면_워커가_집어_끝낸다() throws Exception {
        Job registered = jobs.register(A, UUID.randomUUID(), SURVEY, new BigDecimal("70.0"));

        Job finished = await(A, registered.jobId());

        assertThat(finished.status()).isEqualTo(AiRoutineRecommendationJobStatus.SUCCEEDED);
        assertThat(finished.result().comment()).isEqualTo("전신을 고르게 했다.");
        assertThat(finished.result().remainingCount()).isEqualTo(4);
        Map<String, Object> row =
                jdbc.queryForMap(
                        "select survey, weight_kg, lease_token, active_member_id, attempts,"
                                + " recommendation_id from ai_routine_recommendation_job where id = ?",
                        registered.jobId());
        assertThat(row.get("survey")).isNull();
        assertThat(row.get("weight_kg")).isNull();
        assertThat(row.get("lease_token")).isNull();
        assertThat(row.get("active_member_id")).isNull();
        assertThat(((Number) row.get("attempts")).intValue()).isEqualTo(1);
        assertThat(((Number) row.get("recommendation_id")).longValue())
                .isEqualTo(finished.result().recommendationId());
        assertThat(recommendationCount(A)).isEqualTo(1);

        // 기존 동기 경로도 같은 워커를 거쳐 결과를 받는다
        AiRoutineRecommendationService.Result legacy = service.recommend(A, SURVEY, null);

        assertThat(legacy.remainingCount()).isEqualTo(3);
        assertThat(recommendationCount(A)).isEqualTo(2);
    }

    @Test
    void 시도를_다해_실패한_작업의_이용권을_한_번_돌려준다() throws Exception {
        // 서버가 마지막 시도 도중에 죽은 작업이다. 임대가 끝나면 다른 워커가 실패로 끝낸다
        passes.grant(A, 98_171_001L, 1);
        CountDownLatch release = new CountDownLatch(1);
        given(recommender.recommend(any())).willAnswer(invocation -> held(release));
        Job registered = jobs.register(A, UUID.randomUUID(), SURVEY, null);
        waitUntil(() -> runningCount(A) == 1);
        Boolean used =
                new TransactionTemplate(transactionManager)
                        .execute(status -> passes.use(A, registered.jobId()));
        assertThat(used).isTrue();
        assertThat(passes.balance(A)).isZero();

        jdbc.update(
                "update ai_routine_recommendation_job set attempts = ?, lease_token = 'dead',"
                        + " lease_until = NOW(6) - INTERVAL 1 SECOND where id = ?",
                AiRoutineRecommendationJob.MAX_ATTEMPTS,
                registered.jobId());
        waitUntil(() -> activeCount(A) == 0);
        release.countDown();

        assertThat(passes.balance(A)).isEqualTo(1);
        assertThat(recommendationCount(A)).isZero();
    }

    @Test
    void 기존과_새_경로를_섞어_보내도_진행_중은_하나() throws Exception {
        // T17. AI를 붙잡아 먼저 등록된 작업이 끝나지 않게 한다
        CountDownLatch release = new CountDownLatch(1);
        given(recommender.recommend(any())).willAnswer(invocation -> held(release));
        CyclicBarrier start = new CyclicBarrier(2);

        CompletableFuture<Object> legacy =
                CompletableFuture.supplyAsync(
                        () -> outcome(start, () -> service.recommend(A, SURVEY, null)));
        CompletableFuture<Object> fresh =
                CompletableFuture.supplyAsync(
                        () ->
                                outcome(
                                        start,
                                        () -> jobs.register(A, UUID.randomUUID(), SURVEY, null)));

        // 새 경로는 바로 답한다. 이긴 쪽의 작업은 AI에서 붙잡혀 있다
        Object freshOutcome = fresh.get(WAIT.toSeconds(), TimeUnit.SECONDS);
        waitUntil(() -> legacy.isDone() || activeCount(A) == 1 && runningCount(A) == 1);
        assertThat(activeCount(A)).isEqualTo(1);
        assertThat(jobCount(A)).isEqualTo(1);

        release.countDown();
        Object legacyOutcome = legacy.get(WAIT.toSeconds(), TimeUnit.SECONDS);
        List<Object> outcomes = List.of(legacyOutcome, freshOutcome);
        assertThat(outcomes)
                .filteredOn(o -> o instanceof BusinessException)
                .singleElement()
                .extracting(o -> ((BusinessException) o).getErrorCode())
                .isEqualTo(ErrorCode.WORKOUT_AI_RECOMMENDATION_IN_PROGRESS);
        if (freshOutcome instanceof Job job) {
            assertThat(await(A, job.jobId()).status())
                    .isEqualTo(AiRoutineRecommendationJobStatus.SUCCEEDED);
        }
        assertThat(jobCount(A)).isEqualTo(1);
        assertThat(recommendationCount(A)).isEqualTo(1);
    }

    @Test
    void 종료하면_남은_작업을_대기로_돌려_바로_집을_수_있게_한다() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        given(recommender.recommend(any())).willAnswer(invocation -> held(release));
        Job registered = jobs.register(B, UUID.randomUUID(), SURVEY, null);
        waitUntil(() -> runningCount(B) == 1);

        try {
            // shutdown-grace(1초) 안에 끝나지 않는 작업은 임대 토큰 조건으로 대기로 돌린다.
            // 서버 사정으로 끊긴 시도라 세지 않는다(플랜 7장 2026-11-28)
            worker.stop();

            Map<String, Object> row =
                    jdbc.queryForMap(
                            "select status, lease_token, lease_until, attempts from ai_routine_recommendation_job where id = ?",
                            registered.jobId());
            assertThat(row.get("status")).isEqualTo("PENDING");
            assertThat(row.get("lease_token")).isNull();
            assertThat(row.get("lease_until")).isNull();
            assertThat(((Number) row.get("attempts")).intValue()).isZero();
            assertThat(recommendationCount(B)).isZero();
        } finally {
            release.countDown();
            worker.start();
        }

        // 다시 뜬 워커가 바로 집어 끝낸다. 끊긴 시도를 세지 않았으므로 시도 수는 1이다
        given(recommender.recommend(any())).willReturn(Optional.of(recommendation));
        Job finished = await(B, registered.jobId());
        assertThat(finished.status()).isEqualTo(AiRoutineRecommendationJobStatus.SUCCEEDED);
        assertThat(recommendationCount(B)).isEqualTo(1);
        assertThat(
                        jdbc.queryForObject(
                                "select attempts from ai_routine_recommendation_job where id = ?",
                                Integer.class,
                                registered.jobId()))
                .isEqualTo(1);
    }

    /** AI 대기를 흉내 낸다. 워커 종료가 실행기 스레드를 끊으면 AI 실패처럼 빈 결과를 준다. */
    private Optional<Recommendation> held(CountDownLatch release) {
        try {
            release.await(WAIT.toSeconds(), TimeUnit.SECONDS);
            return Optional.of(recommendation);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
    }

    private static Object outcome(CyclicBarrier start, java.util.function.Supplier<?> call) {
        try {
            start.await(10, TimeUnit.SECONDS);
            return call.get();
        } catch (BusinessException e) {
            return e;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private Job await(long member, long jobId) throws InterruptedException {
        long deadline = System.nanoTime() + WAIT.toNanos();
        Job job = jobs.get(member, jobId);
        while (job.status().isActive() && System.nanoTime() < deadline) {
            Thread.sleep(100);
            job = jobs.get(member, jobId);
        }
        return job;
    }

    private static void waitUntil(BooleanSupplier condition) throws InterruptedException {
        long deadline = System.nanoTime() + WAIT.toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("조건을 기다리다 시간이 다했다");
            }
            Thread.sleep(50);
        }
    }

    private long activeCount(long member) {
        return count(
                "select count(*) from ai_routine_recommendation_job where active_member_id = ?",
                member);
    }

    private long runningCount(long member) {
        return count(
                "select count(*) from ai_routine_recommendation_job where member_id = ? and status = 'RUNNING'",
                member);
    }

    private long jobCount(long member) {
        return count(
                "select count(*) from ai_routine_recommendation_job where member_id = ?", member);
    }

    private long recommendationCount(long member) {
        return count("select count(*) from ai_routine_recommendation where member_id = ?", member);
    }

    private long count(String sql, long member) {
        Long count = jdbc.queryForObject(sql, Long.class, member);
        return count == null ? 0 : count;
    }
}

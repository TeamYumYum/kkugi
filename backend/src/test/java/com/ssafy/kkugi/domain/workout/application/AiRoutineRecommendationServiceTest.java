package com.ssafy.kkugi.domain.workout.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.workout.AiRoutineRecommendationFixtures;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommendationJobRunner.Outcome;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Experience;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Goal;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Recommendation;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.RecommendedExercise;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.RecommendedRoutine;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.SessionLength;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Style;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Survey;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJob;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJobLeaseRepository;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJobLeaseRepository.ClaimedJob;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJobRepository;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationRepository;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordData;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * 플랜 S15P31E101-573 인수 테스트 T14-T16과 리뷰 반영 테스트(주 경계, 진행 중 409), S15P31E101-807 T15·T16(기존 경로 래퍼).
 *
 * <p>807부터 같은 회원의 진행 중 작업은 하나라 같은 회원의 동시 요청은 409다. 그래서 저장 단계의 순번 경합은 진행 중 작업 두 개(H2에는 진행 중 유일 키가
 * 없다)를 실행 단계에서 동시에 저장해 본다. 혼합 버전 배포 구간에서 옛 서버와 새 워커가 함께 저장하는 경우에 해당한다. 같은 순번을 센 두 저장 중 어느 쪽이 남을지는
 * DB 유일 키가 정한다.
 */
class AiRoutineRecommendationServiceTest extends AiRoutineRecommendationFixtures {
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
                    null);

    @Autowired AiRoutineRecommendationService service;
    @Autowired RoutineRecommendationService ruleRecommendations;
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired AiRoutineRecommendationJobRepository jobs;
    @Autowired AiRoutineRecommendationJobLeaseRepository leases;
    @Autowired AiRoutineRecommendationJobRunner runner;
    @Autowired AiRoutineRecommendationJobService jobService;
    @Autowired AiRoutineRecommendationJobMetrics metrics;
    @Autowired AiRoutinePassService passes;
    @Autowired MeterRegistry meterRegistry;
    @MockitoSpyBean AiRoutineRecommendationRepository spiedRecommendations;

    @Test
    void 남은_횟수가_있으면_동시_저장이_모두_성공한다() throws Exception {
        seedRows(A, thisWeek(), 2);

        List<Outcome> outcomes = concurrently();

        assertThat(outcomes).containsExactly(Outcome.SUCCEEDED, Outcome.SUCCEEDED);
        assertThat(ordinals()).containsExactly(1, 2, 3, 4);
    }

    @Test
    void 마지막_한_번에_동시_저장이_오면_하나만_성공한다() throws Exception {
        seedRows(A, thisWeek(), 4);

        List<Outcome> outcomes = concurrently();

        assertThat(outcomes).containsExactlyInAnyOrder(Outcome.SUCCEEDED, Outcome.FAILED);
        assertThat(
                        jdbc.queryForList(
                                "select failure_code from ai_routine_recommendation_job where member_id = ? and status = 'FAILED'",
                                String.class,
                                A))
                .containsExactly("WORKOUT_AI_RECOMMENDATION_LIMIT_EXCEEDED");
        assertThat(rows(A)).isEqualTo(5);
    }

    @Test
    void 기존_경로는_작업을_거쳐_같은_결과를_준다() {
        // 807 T15. 응답 모양은 컨트롤러 테스트가 본다. 여기서는 작업 행과 기존 경로 지표를 본다
        double before = legacyCalls();

        AiRoutineRecommendationService.Result result = service.recommend(A, SURVEY, null);

        assertThat(result.comment()).isEqualTo("가슴과 하체를 나눠 했다.");
        assertThat(result.remainingCount()).isEqualTo(4);
        assertThat(result.routines()).extracting(r -> r.key()).containsExactly("AI_1", "AI_2");
        assertThat(rows(A)).isEqualTo(1);
        assertThat(jobRows(A)).isEqualTo(1);
        Long jobId =
                jdbc.queryForObject(
                        "select id from ai_routine_recommendation_job where member_id = ?",
                        Long.class,
                        A);
        Map<String, Object> job = jobRow(jobId);
        assertThat(job.get("status")).isEqualTo("SUCCEEDED");
        assertThat(((Number) job.get("recommendation_id")).longValue())
                .isEqualTo(result.recommendationId());
        assertThat(job.get("survey")).isNull();
        assertThat(legacyCalls()).isEqualTo(before + 1);
    }

    @Test
    void 기존_경로가_시간을_넘기면_503이고_작업은_계속된다() {
        // 807 T16. 워커가 작업을 집지 않는 동안 기다리는 시간을 넘긴다. 55초 대신 짧은 시간으로 본다
        inlineWorker.pause();
        AiRoutineRecommendationService impatient =
                new AiRoutineRecommendationService(
                        recommendations,
                        new AiRoutineRecommendationEngine(
                                recommendations, catalog, profiles, recommender, passes),
                        jobService,
                        ruleRecommendations,
                        passes,
                        metrics,
                        Duration.ofMillis(300),
                        Duration.ofMillis(50));

        assertThatThrownBy(() -> impatient.recommend(A, SURVEY, null))
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.WORKOUT_AI_RECOMMENDATION_UNAVAILABLE);
        assertThat(rows(A)).isZero();
        assertThat(
                        jdbc.queryForObject(
                                "select status from ai_routine_recommendation_job where member_id = ?",
                                String.class,
                                A))
                .isEqualTo("PENDING");

        // 작업은 취소되지 않았다. 워커가 끝내면 사용 현황에 나타난다
        inlineWorker.drain();

        assertThat(service.usage(A).usedCount()).isEqualTo(1);
        assertThat(
                        jdbc.queryForObject(
                                "select status from ai_routine_recommendation_job where member_id = ?",
                                String.class,
                                A))
                .isEqualTo("SUCCEEDED");
    }

    @Test
    void AI_결과_다시_확인() {
        // 후보 밖 ID
        given(recommender.recommend(any()))
                .willReturn(
                        Optional.of(
                                single(new RecommendedExercise(999_999_999L, 3, 10, null, 60))));
        assertUnavailable();
        // 범위 밖 세트
        given(recommender.recommend(any()))
                .willReturn(Optional.of(single(new RecommendedExercise(chest, 11, 10, null, 60))));
        assertUnavailable();
        // 기록 방식과 맞지 않는 값(시간 종목에 횟수)
        given(recommender.recommend(any()))
                .willReturn(Optional.of(single(new RecommendedExercise(cardio, 1, 10, null, 0))));
        assertUnavailable();

        // AI를 기다리는 사이 꺼진 운동은 그 자리만 빠지고 남은 자리는 번호를 둔다
        given(recommender.recommend(any()))
                .willAnswer(
                        invocation -> {
                            deactivate(chest);
                            return Optional.of(recommendation());
                        });
        AiRoutineRecommendationService.Result result = service.recommend(A, SURVEY, null);
        assertThat(result.routines().getFirst().exercises())
                .extracting(e -> e.slot() + ":" + e.exerciseId())
                .containsExactly("2:" + core, "3:" + cardio);
        assertThat(rows(A)).isEqualTo(1);

        // 모두 꺼져 빈 결과면 실패이고 세지 않는다
        given(recommender.recommend(any()))
                .willAnswer(
                        invocation -> {
                            deactivate(core);
                            deactivate(cardio);
                            deactivate(legs);
                            return Optional.of(recommendation());
                        });
        assertThatThrownBy(() -> service.recommend(A, SURVEY, null))
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.WORKOUT_AI_RECOMMENDATION_UNAVAILABLE);
        assertThat(rows(A)).isEqualTo(1);
    }

    @Test
    void 일요일_밤에_보내고_월요일에_저장하면_새_주에_센다() {
        LocalDate sunday = LocalDate.of(2026, 11, 8);
        LocalDate monday = sunday.plusDays(1);
        MovableClock clock =
                new MovableClock(
                        sunday.atTime(23, 59, 30).atZone(WorkoutRecordData.SEOUL).toInstant());
        AiRoutineRecommendationJobRunner atBoundary = runner(clock);
        // 일요일이 속한 주에 4회를 썼다. AI를 기다리는 사이 월요일이 되면 그 주의 5번째가 아니라 새 주의 첫 번째로 저장한다
        seedRows(A, sunday.minusDays(6), 4);
        ClaimedJob job = runningJob(A);
        given(recommender.recommend(any()))
                .willAnswer(
                        invocation -> {
                            clock.instant =
                                    monday.atTime(0, 0, 30)
                                            .atZone(WorkoutRecordData.SEOUL)
                                            .toInstant();
                            return Optional.of(recommendation());
                        });

        assertThat(atBoundary.run(job)).isEqualTo(Outcome.SUCCEEDED);

        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from ai_routine_recommendation where member_id = ? and week_start_date = ? and ordinal = 1",
                                Long.class,
                                A,
                                monday))
                .isEqualTo(1);
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from ai_routine_recommendation where member_id = ? and week_start_date = ?",
                                Long.class,
                                A,
                                sunday.minusDays(6)))
                .isEqualTo(4);
    }

    @Test
    void 같은_회원의_추천이_진행_중이면_409() throws Exception {
        CountDownLatch entered = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        given(recommender.recommend(any()))
                .willAnswer(
                        invocation -> {
                            entered.countDown();
                            release.await(10, TimeUnit.SECONDS);
                            return Optional.of(recommendation());
                        });
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Future<AiRoutineRecommendationService.Result> first =
                    pool.submit(() -> service.recommend(A, SURVEY, null));
            assertThat(entered.await(10, TimeUnit.SECONDS)).isTrue();

            // (1) 첫 요청이 AI를 기다리는 동안 같은 회원의 두 번째 요청은 409이고 AI를 부르지 않는다
            assertThatThrownBy(() -> service.recommend(A, SURVEY, null))
                    .extracting(e -> ((BusinessException) e).getErrorCode())
                    .isEqualTo(ErrorCode.WORKOUT_AI_RECOMMENDATION_IN_PROGRESS);
            verify(recommender, times(1)).recommend(any());
            // (3) 다른 회원은 막히지 않는다
            given(recommender.recommend(any())).willReturn(Optional.of(recommendation()));
            assertThat(service.recommend(B, SURVEY, null)).isNotNull();

            release.countDown();
            assertThat(first.get(10, TimeUnit.SECONDS)).isNotNull();
        } finally {
            release.countDown();
            pool.shutdownNow();
        }

        // (2) 첫 요청이 끝나면 다시 받을 수 있다
        assertThat(service.recommend(A, SURVEY, null)).isNotNull();
        assertThat(rows(A)).isEqualTo(2);
        assertThat(rows(B)).isEqualTo(1);
    }

    @Test
    void AI가_실패해도_진행_중_표시를_푼다() {
        given(recommender.recommend(any())).willReturn(Optional.empty());
        assertThatThrownBy(() -> service.recommend(A, SURVEY, null))
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.WORKOUT_AI_RECOMMENDATION_UNAVAILABLE);

        given(recommender.recommend(any())).willReturn(Optional.of(recommendation()));
        assertThat(service.recommend(A, SURVEY, null)).isNotNull();
        assertThat(rows(A)).isEqualTo(1);
    }

    /** 이 테스트의 대역과 시계를 쓰는 실행 단계 하나. */
    private AiRoutineRecommendationJobRunner runner(Clock clock) {
        return new AiRoutineRecommendationJobRunner(
                jobs,
                leases,
                new AiRoutineRecommendationEngine(
                        recommendations, catalog, profiles, recommender, passes, clock),
                metrics,
                passes,
                transactionManager);
    }

    /** 회원의 작업을 하나 등록하고 집는다. H2에는 진행 중 유일 키가 없어 한 회원의 진행 중 작업을 여럿 만들 수 있다. */
    private ClaimedJob runningJob(long member) {
        long id =
                jobs.saveAndFlush(
                                AiRoutineRecommendationJob.register(
                                        member,
                                        UUID.randomUUID(),
                                        AiRoutineRecommendationSurveys.toMap(SURVEY),
                                        null,
                                        LocalDateTime.now(WorkoutRecordData.SEOUL)))
                        .getId();
        return inlineWorker.claim(id);
    }

    private double legacyCalls() {
        var counter =
                meterRegistry.find(AiRoutineRecommendationJobMetrics.LEGACY_CALLS_METRIC).counter();
        return counter == null ? 0 : counter.count();
    }

    /** 테스트 안에서 옮길 수 있는 한국 시간 시계. */
    private static final class MovableClock extends Clock {
        private volatile Instant instant;

        MovableClock(Instant instant) {
            this.instant = instant;
        }

        @Override
        public ZoneId getZone() {
            return WorkoutRecordData.SEOUL;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }

    private void assertUnavailable() {
        assertThatThrownBy(() -> service.recommend(A, SURVEY, null))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(ErrorCode.WORKOUT_AI_RECOMMENDATION_UNAVAILABLE);
        assertThat(rows(A)).isZero();
    }

    private static Recommendation single(RecommendedExercise exercise) {
        return new Recommendation(
                List.of(new RecommendedRoutine("루틴", 3, List.of(exercise))), "설명", false, "m");
    }

    /**
     * 같은 회원의 진행 중 작업 두 개를 동시에 실행한다. 저장 단계의 첫 횟수 읽기에서 두 실행을 장벽으로 맞춘다. 그래서 두 실행이 같은 순번을 세고 함께 저장하고,
     * 한쪽은 유일 키에 막혀 새 트랜잭션에서 다시 센다. 각 실행의 결과를 작업 등록 순서로 돌려준다.
     */
    private List<Outcome> concurrently() throws Exception {
        List<ClaimedJob> claimed = List.of(runningJob(A), runningJob(A));
        CyclicBarrier counted = new CyclicBarrier(2);
        ThreadLocal<Integer> calls = ThreadLocal.withInitial(() -> 0);
        doAnswer(
                        invocation -> {
                            // 저장소 대역은 JDK 프록시라 실제 메서드를 부를 수 없다. 같은 트랜잭션 연결로 같은 수를 센다
                            long count =
                                    jdbc.queryForObject(
                                            "select count(*) from ai_routine_recommendation where member_id = ? and week_start_date = ?",
                                            Long.class,
                                            invocation.getArgument(0),
                                            invocation.getArgument(1));
                            calls.set(calls.get() + 1);
                            if (calls.get() == 1) {
                                counted.await(10, TimeUnit.SECONDS);
                            }
                            return count;
                        })
                .when(spiedRecommendations)
                .countByMemberIdAndWeekStartDate(any(), any());
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<Outcome>> futures = new ArrayList<>();
            for (ClaimedJob job : claimed) {
                futures.add(pool.submit(() -> runner.run(job)));
            }
            List<Outcome> outcomes = new ArrayList<>();
            for (Future<Outcome> future : futures) {
                outcomes.add(future.get(30, TimeUnit.SECONDS));
            }
            // 실행마다 저장 때 한 번, 유일 키에 막힌 쪽이 다시 세는 한 번
            verify(spiedRecommendations, times(3)).countByMemberIdAndWeekStartDate(any(), any());
            return outcomes;
        } finally {
            pool.shutdownNow();
        }
    }

    private List<Integer> ordinals() {
        return jdbc.queryForList(
                "select ordinal from ai_routine_recommendation where member_id = ? and week_start_date = ? order by ordinal",
                Integer.class,
                A,
                thisWeek());
    }
}

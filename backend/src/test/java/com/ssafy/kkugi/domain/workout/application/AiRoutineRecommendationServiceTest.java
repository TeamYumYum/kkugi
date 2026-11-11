package com.ssafy.kkugi.domain.workout.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.workout.AiRoutineRecommendationFixtures;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Experience;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Goal;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Recommendation;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.RecommendedExercise;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.RecommendedRoutine;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.SessionLength;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Style;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Survey;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationRepository;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordData;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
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
 * 플랜 S15P31E101-573 인수 테스트 T14-T16과 리뷰 반영 테스트(주 경계, 진행 중 409). 동시 요청은 실제 스레드 두 개로 보내고, 같은 순번을 센 두
 * 저장 중 어느 쪽이 남을지는 DB 유일 키가 정한다.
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
    @MockitoSpyBean AiRoutineRecommendationRepository spiedRecommendations;

    @Test
    void 남은_횟수가_있으면_동시_요청이_모두_성공한다() throws Exception {
        seedRows(A, thisWeek(), 2);

        List<Object> outcomes = concurrently();

        assertThat(outcomes).allMatch(o -> o instanceof AiRoutineRecommendationService.Result);
        assertThat(ordinals()).containsExactly(1, 2, 3, 4);
    }

    @Test
    void 마지막_한_번에_동시_요청이_오면_하나만_성공한다() throws Exception {
        seedRows(A, thisWeek(), 4);

        List<Object> outcomes = concurrently();

        assertThat(outcomes)
                .filteredOn(o -> o instanceof AiRoutineRecommendationService.Result)
                .hasSize(1);
        assertThat(outcomes)
                .filteredOn(o -> o instanceof BusinessException)
                .singleElement()
                .extracting(o -> ((BusinessException) o).getErrorCode())
                .isEqualTo(ErrorCode.WORKOUT_AI_RECOMMENDATION_LIMIT_EXCEEDED);
        assertThat(rows(A)).isEqualTo(5);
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
        AiRoutineRecommendationService atBoundary = server(clock);
        // 일요일이 속한 주에 4회를 썼다. AI를 기다리는 사이 월요일이 되면 그 주의 5번째가 아니라 새 주의 첫 번째로 저장한다
        seedRows(A, sunday.minusDays(6), 4);
        given(recommender.recommend(any()))
                .willAnswer(
                        invocation -> {
                            clock.instant =
                                    monday.atTime(0, 0, 30)
                                            .atZone(WorkoutRecordData.SEOUL)
                                            .toInstant();
                            return Optional.of(recommendation());
                        });

        atBoundary.recommend(A, SURVEY, null);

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

    /** 이 테스트의 대역을 쓰는 서비스 하나. 진행 중 표시는 서비스(서버)마다 따로다. */
    private AiRoutineRecommendationService server(Clock clock) {
        return new AiRoutineRecommendationService(
                recommendations,
                catalog,
                profiles,
                recommender,
                ruleRecommendations,
                transactionManager,
                clock);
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
     * 두 요청을 동시에 보낸다. 저장 단계의 첫 횟수 읽기(요청마다 두 번째 읽기)에서 두 요청을 장벽으로 맞춘다. 그래서 두 요청이 같은 순번을 세고 함께 저장하고,
     * 한쪽은 유일 키에 막혀 새 트랜잭션에서 다시 센다. 각 요청의 결과나 예외를 돌려준다.
     */
    private List<Object> concurrently() throws Exception {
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
                            if (calls.get() == 2) {
                                counted.await(10, TimeUnit.SECONDS);
                            }
                            return count;
                        })
                .when(spiedRecommendations)
                .countByMemberIdAndWeekStartDate(any(), any());
        // 같은 서버 안에서는 진행 중 막기가 두 번째 요청을 409로 돌려보낸다. 서버 두 대(블루그린 전환 중)처럼 서비스를 둘 만들어 유일 키를 시험한다
        List<AiRoutineRecommendationService> servers =
                List.of(
                        server(Clock.system(WorkoutRecordData.SEOUL)),
                        server(Clock.system(WorkoutRecordData.SEOUL)));
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Future<Object>> futures = new ArrayList<>();
            for (AiRoutineRecommendationService server : servers) {
                futures.add(
                        pool.submit(
                                () -> {
                                    try {
                                        return server.recommend(A, SURVEY, null);
                                    } catch (BusinessException e) {
                                        return e;
                                    }
                                }));
            }
            List<Object> outcomes = new ArrayList<>();
            for (Future<Object> future : futures) {
                outcomes.add(future.get(30, TimeUnit.SECONDS));
            }
            // 요청마다 확인·저장 두 번, 유일 키에 막힌 쪽이 다시 세는 한 번
            verify(spiedRecommendations, times(5)).countByMemberIdAndWeekStartDate(any(), any());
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

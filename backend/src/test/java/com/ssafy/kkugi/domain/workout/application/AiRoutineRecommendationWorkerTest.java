package com.ssafy.kkugi.domain.workout.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.clearInvocations;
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
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJobLeaseRepository.ClaimedJob;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 플랜 S15P31E101-807 인수 테스트 T7-T9와 실패 분류를 작업 실행 단계에서 본다. 운영 워커의 집기({@code SKIP LOCKED})는 H2에서 돌지
 * 않으므로 테스트용 워커가 조건부 UPDATE로 집고, 실행은 운영과 같은 {@link AiRoutineRecommendationJobRunner}가 한다. 집기와 이어받기,
 * 동시 집기는 MySQL 통합 테스트가 본다.
 */
class AiRoutineRecommendationWorkerTest extends AiRoutineRecommendationFixtures {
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
    @Autowired AiRoutineRecommendationJobRunner runner;

    @BeforeEach
    void pauseWorker() {
        inlineWorker.pause();
        clearInvocations(recommender);
    }

    @Test
    void 성공하면_추천을_저장하고_SUCCEEDED() {
        // T7
        long jobId = register();

        Outcome outcome = inlineWorker.claimAndRun(jobId);

        assertThat(outcome).isEqualTo(Outcome.SUCCEEDED);
        assertThat(rows(A)).isEqualTo(1);
        Map<String, Object> row = jobRow(jobId);
        assertThat(row.get("status")).isEqualTo("SUCCEEDED");
        assertThat(((Number) row.get("recommendation_id")).longValue())
                .isEqualTo(
                        jdbc.queryForObject(
                                "select id from ai_routine_recommendation where member_id = ?",
                                Long.class,
                                A));
        assertThat(row.get("comment")).isEqualTo("가슴과 하체를 나눠 했다.");
        assertThat(row.get("survey")).isNull();
        assertThat(row.get("weight_kg")).isNull();
        assertThat(row.get("lease_token")).isNull();
        assertThat(row.get("finished_at")).isNotNull();
        // 진행 중이 풀려 다시 등록할 수 있다
        assertThat(jobs.register(A, UUID.randomUUID(), SURVEY, null).jobId()).isNotEqualTo(jobId);
    }

    @Test
    void AI_실패는_두_번까지_시도하고_FAILED() {
        // T8
        given(recommender.recommend(any())).willReturn(Optional.empty());
        long jobId = register();

        assertThat(inlineWorker.claimAndRun(jobId)).isEqualTo(Outcome.RELEASED);
        Map<String, Object> afterFirst = jobRow(jobId);
        assertThat(afterFirst.get("status")).isEqualTo("PENDING");
        // AI 실패 뒤 release는 시도를 센다. 종료 때처럼 세지 않는 release였다면 0이다
        assertThat(afterFirst.get("attempts")).isEqualTo(1);
        assertThat(afterFirst.get("survey")).isNotNull();

        // 두 번째 시도는 예외로 실패한다. 예외도 AI 실패로 본다
        given(recommender.recommend(any())).willThrow(new IllegalStateException("연결 끊김"));
        assertThat(inlineWorker.claimAndRun(jobId)).isEqualTo(Outcome.FAILED);

        Map<String, Object> row = jobRow(jobId);
        assertThat(row.get("status")).isEqualTo("FAILED");
        assertThat(row.get("attempts")).isEqualTo(2);
        assertThat(row.get("failure_code")).isEqualTo("WORKOUT_AI_RECOMMENDATION_UNAVAILABLE");
        assertThat(row.get("survey")).isNull();
        verify(recommender, times(2)).recommend(any());
        assertThat(rows(A)).isZero();
    }

    @Test
    void 계약_밖_결과는_다시_시도하지_않고_FAILED() {
        // T9
        given(recommender.recommend(any()))
                .willReturn(
                        Optional.of(
                                new Recommendation(
                                        List.of(
                                                new RecommendedRoutine(
                                                        "루틴",
                                                        3,
                                                        List.of(
                                                                new RecommendedExercise(
                                                                        999_999_999L,
                                                                        3,
                                                                        10,
                                                                        null,
                                                                        60)))),
                                        "설명",
                                        false,
                                        "m")));
        long jobId = register();

        assertThat(inlineWorker.claimAndRun(jobId)).isEqualTo(Outcome.FAILED);

        Map<String, Object> row = jobRow(jobId);
        assertThat(row.get("status")).isEqualTo("FAILED");
        assertThat(row.get("attempts")).isEqualTo(1);
        assertThat(row.get("failure_code")).isEqualTo("WORKOUT_AI_RECOMMENDATION_UNAVAILABLE");
        verify(recommender, times(1)).recommend(any());
        assertThat(rows(A)).isZero();
    }

    @Test
    void 운동이_모두_꺼지면_다시_시도하지_않고_FAILED() {
        long jobId = register();
        given(recommender.recommend(any()))
                .willAnswer(
                        invocation -> {
                            deactivate(chest);
                            deactivate(core);
                            deactivate(cardio);
                            deactivate(legs);
                            return Optional.of(recommendation());
                        });

        assertThat(inlineWorker.claimAndRun(jobId)).isEqualTo(Outcome.FAILED);

        assertThat(jobRow(jobId).get("failure_code"))
                .isEqualTo("WORKOUT_AI_RECOMMENDATION_UNAVAILABLE");
        assertThat(rows(A)).isZero();
    }

    @Test
    void 저장_때_한도를_넘으면_LIMIT_EXCEEDED() {
        long jobId = register();
        // 등록 뒤 혼합 버전 구간의 옛 서버가 5회를 채웠다
        seedRows(A, thisWeek(), 5);

        assertThat(inlineWorker.claimAndRun(jobId)).isEqualTo(Outcome.FAILED);

        assertThat(jobRow(jobId).get("failure_code"))
                .isEqualTo("WORKOUT_AI_RECOMMENDATION_LIMIT_EXCEEDED");
        assertThat(rows(A)).isEqualTo(5);
    }

    @Test
    void 온보딩_정보가_사라지면_FAILED() {
        long jobId = register();
        given(profiles.findProfile(A)).willReturn(Optional.empty());

        assertThat(inlineWorker.claimAndRun(jobId)).isEqualTo(Outcome.FAILED);

        assertThat(jobRow(jobId).get("failure_code")).isEqualTo("MEMBER_NOT_ONBOARDED");
        verify(recommender, times(0)).recommend(any());
    }

    @Test
    void 임대를_잃은_실행의_결과는_버린다() {
        // T12의 H2 판. AI를 기다리는 사이 다른 워커가 이어받아 토큰이 바뀌었다
        long jobId = register();
        given(recommender.recommend(any()))
                .willAnswer(
                        invocation -> {
                            jdbc.update(
                                    "update ai_routine_recommendation_job set lease_token = ? where id = ?",
                                    UUID.randomUUID().toString(),
                                    jobId);
                            return Optional.of(recommendation());
                        });

        assertThat(inlineWorker.claimAndRun(jobId)).isEqualTo(Outcome.LEASE_LOST);

        assertThat(rows(A)).isZero();
        assertThat(jobRow(jobId).get("status")).isEqualTo("RUNNING");
    }

    @Test
    void 이미_끝난_작업의_임대로는_실행하지_않는다() {
        long jobId = register();
        ClaimedJob claimed = inlineWorker.claim(jobId);
        assertThat(runner.run(claimed)).isEqualTo(Outcome.SUCCEEDED);
        clearInvocations(recommender);

        assertThat(runner.run(claimed)).isEqualTo(Outcome.LEASE_LOST);

        verify(recommender, times(0)).recommend(any());
        assertThat(rows(A)).isEqualTo(1);
    }

    @Test
    void 긴_설명도_그대로_저장한다() {
        // comment 칸은 TEXT다. 길이 상한은 AI 쪽 스키마가 지킨다
        String longComment = "가".repeat(500);
        Recommendation base = recommendation();
        given(recommender.recommend(any()))
                .willReturn(
                        Optional.of(
                                new Recommendation(
                                        base.routines(), longComment, false, base.model())));
        long jobId = register();

        assertThat(inlineWorker.claimAndRun(jobId)).isEqualTo(Outcome.SUCCEEDED);

        assertThat(jobRow(jobId).get("comment")).isEqualTo(longComment);
        assertThat(jobs.get(A, jobId).result().comment()).isEqualTo(longComment);
    }

    private long register() {
        return jobs.register(A, UUID.randomUUID(), SURVEY, null).jobId();
    }
}

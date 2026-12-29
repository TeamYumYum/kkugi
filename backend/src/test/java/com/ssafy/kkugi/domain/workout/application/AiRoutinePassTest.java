package com.ssafy.kkugi.domain.workout.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;

import com.ssafy.kkugi.domain.payment.event.PaymentCompleted;
import com.ssafy.kkugi.domain.workout.AiRoutineRecommendationFixtures;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommendationJobService.Job;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Experience;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Goal;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.SessionLength;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Style;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Survey;
import com.ssafy.kkugi.domain.workout.event.AiRoutinePassGrantHandler;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJobStatus;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 결제 플랜 T13·T14. 이용권의 지급, 사용, 복원을 실제 추천 작업과 함께 본다. 동시 사용은 {@code PaymentConcurrencyIT}가 MySQL로 본다.
 */
class AiRoutinePassTest extends AiRoutineRecommendationFixtures {
    private static final long ORDER = 38_900L;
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

    @Autowired AiRoutineRecommendationJobService jobs;
    @Autowired AiRoutineRecommendationService service;
    @Autowired AiRoutinePassService passes;
    @Autowired AiRoutinePassGrantHandler handler;

    @BeforeEach
    void pauseWorker() {
        inlineWorker.pause();
    }

    @Test
    void 같은_결제_이벤트가_여러_번_와도_한_번만_준다() {
        PaymentCompleted event = new PaymentCompleted(ORDER, A, "AI_ROUTINE_5", 5);

        handler.on(event);
        handler.on(event);
        assertThat(passes.balance(A)).isEqualTo(5);

        handler.on(new PaymentCompleted(ORDER + 1, A, "AI_ROUTINE_5", 5));
        handler.on(new PaymentCompleted(ORDER + 2, A, "OTHER", 5));
        assertThat(passes.balance(A)).isEqualTo(10);
        assertThat(passes.balance(B)).isZero();
    }

    @Test
    void 무료_횟수가_남아_있으면_이용권을_쓰지_않는다() {
        passes.grant(A, ORDER, 5);
        seedRows(A, thisWeek(), 4);

        finish(register());

        assertThat(rows(A)).isEqualTo(5);
        assertThat(passes.balance(A)).isEqualTo(5);
    }

    @Test
    void 무료_횟수를_다_쓰면_이용권_수만큼만_더_받는다() {
        passes.grant(A, ORDER, 2);
        seedRows(A, thisWeek(), 5);
        assertThat(service.usage(A).remainingCount()).isEqualTo(2);

        Job first = finish(register());
        assertThat(first.result().remainingCount()).isEqualTo(1);
        finish(register());

        assertThat(service.usage(A).passCount()).isZero();
        assertThat(service.usage(A).remainingCount()).isZero();
        assertThatThrownBy(this::register)
                .isInstanceOfSatisfying(
                        BusinessException.class,
                        e ->
                                assertThat(e.getErrorCode())
                                        .isEqualTo(
                                                ErrorCode
                                                        .WORKOUT_AI_RECOMMENDATION_LIMIT_EXCEEDED));
        assertThat(rows(A)).isEqualTo(7);
    }

    @Test
    void 추천이_실패하면_이용권이_한_번만_돌아온다() {
        passes.grant(A, ORDER, 1);
        seedRows(A, thisWeek(), 5);
        given(recommender.recommend(any())).willReturn(Optional.empty());
        Job job = register();
        assertThat(passes.balance(A)).isZero();

        // 첫 시도는 대기로 돌아가므로 아직 돌려주지 않는다. 두 번째 시도에서 실패로 끝난다
        inlineWorker.claimAndRun(job.jobId());
        assertThat(passes.balance(A)).isZero();
        inlineWorker.claimAndRun(job.jobId());

        assertThat(jobs.get(A, job.jobId()).status())
                .isEqualTo(AiRoutineRecommendationJobStatus.FAILED);
        assertThat(passes.balance(A)).isEqualTo(1);
        assertThat(rows(A)).isEqualTo(5);
    }

    @Test
    void 이용권을_쓴_작업이_새_주에_끝나면_무료_횟수로_저장하고_이용권을_돌려준다() {
        passes.grant(A, ORDER, 1);
        seedRows(A, thisWeek(), 5);
        Job job = register();
        // 등록한 뒤 월요일이 된 상황이다. 이미 받은 추천이 지난주 것이 된다
        jdbc.update(
                "update ai_routine_recommendation set week_start_date = ? where member_id = ?",
                thisWeek().minusWeeks(1),
                A);

        finish(job);

        assertThat(service.usage(A).usedCount()).isEqualTo(1);
        assertThat(passes.balance(A)).isEqualTo(1);
    }

    @Test
    void 이용권을_쓰지_않은_작업이_실패해도_이용권이_늘지_않는다() {
        passes.grant(A, ORDER, 1);
        given(recommender.recommend(any())).willReturn(Optional.empty());
        Job job = register();

        inlineWorker.claimAndRun(job.jobId());
        inlineWorker.claimAndRun(job.jobId());

        assertThat(passes.balance(A)).isEqualTo(1);
    }

    private Job register() {
        return jobs.register(A, UUID.randomUUID(), SURVEY, null);
    }

    private Job finish(Job job) {
        inlineWorker.claimAndRun(job.jobId());
        Job done = jobs.get(A, job.jobId());
        assertThat(done.status()).isEqualTo(AiRoutineRecommendationJobStatus.SUCCEEDED);
        return done;
    }
}

package com.ssafy.kkugi.domain.workout.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.workout.AiRoutineRecommendationFixtures;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommendationJobService.Job;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.DiscomfortArea;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Experience;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Goal;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.SessionLength;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Style;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Survey;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJobStatus;
import com.ssafy.kkugi.domain.workout.model.BodyPart;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 플랜 S15P31E101-807 인수 테스트 T1-T6을 서비스 수준에서 본다. 컨트롤러 수준은 다음 단계에서 더한다. 등록만 보려고 테스트용 워커를 멈추고, 실행이 필요한
 * 테스트만 직접 실행한다.
 */
class AiRoutineRecommendationJobServiceTest extends AiRoutineRecommendationFixtures {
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
                    "  ");

    @Autowired AiRoutineRecommendationJobService jobs;

    @BeforeEach
    void pauseWorker() {
        inlineWorker.pause();
        clearInvocations(recommender);
    }

    @Test
    void 등록하면_대기_작업이_생기고_AI는_부르지_않는다() {
        // T1
        Job job = jobs.register(A, UUID.randomUUID(), SURVEY, new BigDecimal("72.5"));

        assertThat(job.jobId()).isPositive();
        assertThat(job.status()).isEqualTo(AiRoutineRecommendationJobStatus.PENDING);
        assertThat(job.result()).isNull();
        verify(recommender, never()).recommend(any());
        Map<String, Object> row = jobRow(job.jobId());
        assertThat(row.get("status")).isEqualTo("PENDING");
        assertThat(row.get("attempts")).isEqualTo(0);
        assertThat((BigDecimal) row.get("weight_kg")).isEqualByComparingTo("72.5");
        // 공백뿐인 자유 입력은 남기지 않는다
        assertThat((String) row.get("survey"))
                .contains("\"timesPerWeek\"")
                .doesNotContain("freeText");
    }

    @Test
    void 같은_등록_키는_같은_작업() {
        // T2
        UUID key = UUID.randomUUID();
        Job first = jobs.register(A, key, SURVEY, null);

        Job again = jobs.register(A, key, SURVEY, null);

        assertThat(again.jobId()).isEqualTo(first.jobId());
        assertThat(jobRows(A)).isEqualTo(1);

        // 끝난 뒤에 다시 보내도 같은 작업과 결과를 받는다
        inlineWorker.claimAndRun(first.jobId());
        Job finished = jobs.register(A, key, SURVEY, null);

        assertThat(finished.jobId()).isEqualTo(first.jobId());
        assertThat(finished.status()).isEqualTo(AiRoutineRecommendationJobStatus.SUCCEEDED);
        assertThat(finished.result()).isNotNull();
        assertThat(jobRows(A)).isEqualTo(1);
        assertThat(rows(A)).isEqualTo(1);
    }

    @Test
    void 진행_중이면_409() {
        // T3
        jobs.register(A, UUID.randomUUID(), SURVEY, null);

        assertError(
                () -> jobs.register(A, UUID.randomUUID(), SURVEY, null),
                ErrorCode.WORKOUT_AI_RECOMMENDATION_IN_PROGRESS);

        assertThat(jobRows(A)).isEqualTo(1);
        // 다른 회원은 막히지 않는다
        assertThat(jobs.register(B, UUID.randomUUID(), SURVEY, null).status())
                .isEqualTo(AiRoutineRecommendationJobStatus.PENDING);
    }

    @Test
    void 저장과_진행_중을_합쳐_5회면_429() {
        // T4. 진행 중보다 한도를 먼저 본다
        seedRows(A, thisWeek(), 4);
        jobs.register(A, UUID.randomUUID(), SURVEY, null);

        assertError(
                () -> jobs.register(A, UUID.randomUUID(), SURVEY, null),
                ErrorCode.WORKOUT_AI_RECOMMENDATION_LIMIT_EXCEEDED);
        assertThat(jobRows(A)).isEqualTo(1);
    }

    @Test
    void 지난주_추천은_한도에_세지_않는다() {
        seedRows(A, thisWeek().minusWeeks(1), 5);

        assertThat(jobs.register(A, UUID.randomUUID(), SURVEY, null).status())
                .isEqualTo(AiRoutineRecommendationJobStatus.PENDING);
    }

    @Test
    void 설문_규칙_위반과_등록_전_확인은_작업을_만들지_않는다() {
        // T5. 설문 규칙(400)
        Survey overlapped =
                new Survey(
                        3,
                        Style.ANY,
                        Goal.HEALTH,
                        null,
                        List.of(BodyPart.CHEST),
                        List.of(BodyPart.CHEST),
                        List.of(),
                        null,
                        SessionLength.FROM_45_TO_60,
                        Experience.NONE,
                        null);
        Survey customWithoutNote =
                new Survey(
                        3,
                        Style.ANY,
                        Goal.HEALTH,
                        null,
                        List.of(),
                        List.of(),
                        List.of(DiscomfortArea.CUSTOM),
                        null,
                        SessionLength.FROM_45_TO_60,
                        Experience.NONE,
                        null);
        assertError(
                () -> jobs.register(A, UUID.randomUUID(), overlapped, null),
                ErrorCode.INVALID_INPUT);
        assertError(
                () -> jobs.register(A, UUID.randomUUID(), customWithoutNote, null),
                ErrorCode.INVALID_INPUT);
        // 후보 검사(400): 제공 중인 팔 운동이 없다
        Survey focusArm =
                new Survey(
                        3,
                        Style.ANY,
                        Goal.HEALTH,
                        null,
                        List.of(BodyPart.ARM),
                        List.of(),
                        List.of(),
                        null,
                        SessionLength.FROM_45_TO_60,
                        Experience.NONE,
                        null);
        assertError(
                () -> jobs.register(A, UUID.randomUUID(), focusArm, null), ErrorCode.INVALID_INPUT);
        // 온보딩(403)
        given(profiles.findProfile(A)).willReturn(Optional.empty());
        assertError(
                () -> jobs.register(A, UUID.randomUUID(), SURVEY, null),
                ErrorCode.MEMBER_NOT_ONBOARDED);

        assertThat(jobRows(A)).isZero();
        verify(recommender, never()).recommend(any());
    }

    @Test
    void 다른_회원의_작업은_없는_작업과_같다() {
        // T6
        Job job = jobs.register(A, UUID.randomUUID(), SURVEY, null);

        assertError(
                () -> jobs.get(B, job.jobId()), ErrorCode.WORKOUT_AI_RECOMMENDATION_JOB_NOT_FOUND);
        assertError(
                () -> jobs.get(A, Long.MAX_VALUE),
                ErrorCode.WORKOUT_AI_RECOMMENDATION_JOB_NOT_FOUND);
        assertThat(jobs.get(A, job.jobId()).status())
                .isEqualTo(AiRoutineRecommendationJobStatus.PENDING);
    }

    @Test
    void 성공한_작업은_결과를_실패한_작업은_실패_코드를_준다() {
        Job succeeded = jobs.register(A, UUID.randomUUID(), SURVEY, null);
        inlineWorker.claimAndRun(succeeded.jobId());

        Job read = jobs.get(A, succeeded.jobId());

        assertThat(read.status()).isEqualTo(AiRoutineRecommendationJobStatus.SUCCEEDED);
        assertThat(read.failureCode()).isNull();
        assertThat(read.result().comment()).isEqualTo("가슴과 하체를 나눠 했다.");
        assertThat(read.result().remainingCount()).isEqualTo(4);
        assertThat(read.result().routines()).hasSize(2);

        given(recommender.recommend(any())).willReturn(Optional.empty());
        Job failed = jobs.register(B, UUID.randomUUID(), SURVEY, null);
        inlineWorker.claimAndRun(failed.jobId());
        inlineWorker.claimAndRun(failed.jobId());

        Job failedRead = jobs.get(B, failed.jobId());

        assertThat(failedRead.status()).isEqualTo(AiRoutineRecommendationJobStatus.FAILED);
        assertThat(failedRead.failureCode()).isEqualTo("WORKOUT_AI_RECOMMENDATION_UNAVAILABLE");
        assertThat(failedRead.result()).isNull();
    }

    private static void assertError(ThrowingCallable call, ErrorCode code) {
        assertThatThrownBy(call)
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).getErrorCode())
                .isEqualTo(code);
    }
}

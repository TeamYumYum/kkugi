package com.ssafy.kkugi.domain.workout.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

/** 작업 등록 값의 검증과 상태 구분(S15P31E101-807). 전이는 MySQL 통합 테스트가 본다. */
class AiRoutineRecommendationJobTest {
    private static final UUID KEY = UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e");
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 27, 10, 0);
    private static final Map<String, Object> SURVEY = Map.of("timesPerWeek", 3);

    @Test
    void 등록하면_PENDING이고_임대와_결과가_없다() {
        Map<String, Object> survey = new HashMap<>(SURVEY);
        AiRoutineRecommendationJob job =
                AiRoutineRecommendationJob.register(7L, KEY, survey, new BigDecimal("70.5"), NOW);
        survey.put("timesPerWeek", 5);

        assertThat(job.getMemberId()).isEqualTo(7L);
        assertThat(job.getClientRequestId()).isEqualTo(KEY.toString());
        assertThat(job.getStatus()).isEqualTo(AiRoutineRecommendationJobStatus.PENDING);
        assertThat(job.isActive()).isTrue();
        assertThat(job.getSurvey()).containsEntry("timesPerWeek", 3);
        assertThat(job.getWeightKg()).isEqualByComparingTo("70.5");
        assertThat(job.getAttempts()).isZero();
        assertThat(job.getLeaseToken()).isNull();
        assertThat(job.getLeaseUntil()).isNull();
        assertThat(job.getRecommendationId()).isNull();
        assertThat(job.getFailureCode()).isNull();
        assertThat(job.getFinishedAt()).isNull();
        assertThat(job.getCreatedAt()).isEqualTo(NOW);
    }

    @Test
    void 체중은_없어도_된다() {
        assertThat(AiRoutineRecommendationJob.register(7L, KEY, SURVEY, null, NOW).getWeightKg())
                .isNull();
    }

    @Test
    void 체중은_20에서_300까지다() {
        assertThat(
                        AiRoutineRecommendationJob.register(
                                        7L, KEY, SURVEY, new BigDecimal("20"), NOW)
                                .getWeightKg())
                .isEqualByComparingTo("20");
        assertThat(
                        AiRoutineRecommendationJob.register(
                                        7L, KEY, SURVEY, new BigDecimal("300"), NOW)
                                .getWeightKg())
                .isEqualByComparingTo("300");
        assertRejected(
                () ->
                        AiRoutineRecommendationJob.register(
                                7L, KEY, SURVEY, new BigDecimal("19.99"), NOW));
        assertRejected(
                () ->
                        AiRoutineRecommendationJob.register(
                                7L, KEY, SURVEY, new BigDecimal("300.01"), NOW));
    }

    @Test
    void 필수_값이_없으면_만들지_않는다() {
        assertRejected(() -> AiRoutineRecommendationJob.register(null, KEY, SURVEY, null, NOW));
        assertRejected(() -> AiRoutineRecommendationJob.register(0L, KEY, SURVEY, null, NOW));
        assertRejected(() -> AiRoutineRecommendationJob.register(7L, null, SURVEY, null, NOW));
        assertRejected(() -> AiRoutineRecommendationJob.register(7L, KEY, null, null, NOW));
        assertRejected(() -> AiRoutineRecommendationJob.register(7L, KEY, Map.of(), null, NOW));
        assertRejected(() -> AiRoutineRecommendationJob.register(7L, KEY, SURVEY, null, null));
    }

    @Test
    void 진행_중은_PENDING과_RUNNING뿐이다() {
        assertThat(AiRoutineRecommendationJobStatus.values())
                .filteredOn(AiRoutineRecommendationJobStatus::isActive)
                .containsExactlyInAnyOrderElementsOf(
                        List.of(
                                AiRoutineRecommendationJobStatus.PENDING,
                                AiRoutineRecommendationJobStatus.RUNNING));
    }

    private static void assertRejected(ThrowingCallable call) {
        assertThatThrownBy(call).isInstanceOf(IllegalArgumentException.class);
    }
}

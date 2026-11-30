package com.ssafy.kkugi.domain.workout.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.workout.AiRoutineRecommendationFixtures;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJob;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJobRepository;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordData;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** 플랜 S15P31E101-807 인수 테스트 T14. 정리 작업을 직접 부른다. 정해진 시각 실행과 잠금은 스케줄러가 맡는다. */
class AiRoutineRecommendationJobCleanupTest extends AiRoutineRecommendationFixtures {

    @Autowired AiRoutineRecommendationJobCleanup cleanup;
    @Autowired AiRoutineRecommendationJobRepository jobs;

    @Test
    void 끝난_지_7일이_지난_작업을_지운다() {
        LocalDateTime now = LocalDateTime.now(WorkoutRecordData.SEOUL);
        long eightDays = job(A, "SUCCEEDED", now.minusDays(8));
        long eightDaysFailed = job(A, "FAILED", now.minusDays(8));
        long sixDays = job(A, "SUCCEEDED", now.minusDays(6));
        long active = job(B, "PENDING", null);

        assertThat(cleanup.cleanUp()).isGreaterThanOrEqualTo(2);

        assertThat(jobs.findAllById(List.of(eightDays, eightDaysFailed, sixDays, active)))
                .extracting(AiRoutineRecommendationJob::getId)
                .containsExactlyInAnyOrder(sixDays, active);
    }

    private long job(long member, String status, LocalDateTime finishedAt) {
        long id =
                jobs.saveAndFlush(
                                AiRoutineRecommendationJob.register(
                                        member,
                                        UUID.randomUUID(),
                                        Map.of("timesPerWeek", 3),
                                        null,
                                        LocalDateTime.now(WorkoutRecordData.SEOUL).minusDays(9)))
                        .getId();
        jdbc.update(
                "update ai_routine_recommendation_job set status = ?, finished_at = ? where id = ?",
                status,
                finishedAt,
                id);
        return id;
    }
}

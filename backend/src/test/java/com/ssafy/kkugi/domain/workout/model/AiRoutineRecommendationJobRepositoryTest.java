package com.ssafy.kkugi.domain.workout.model;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

/**
 * 작업의 등록과 조회를 H2에서 본다(S15P31E101-807). 상태 전이와 생성 열의 유일 키는 MySQL 전용이라 {@code
 * AiRoutineRecommendationJobConcurrencyIT}가 본다.
 */
@SpringBootTest
@Transactional
class AiRoutineRecommendationJobRepositoryTest {
    private static final long MEMBER = 807_001L;
    private static final long OTHER = 807_002L;
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 27, 10, 0);

    @Autowired private AiRoutineRecommendationJobRepository jobs;
    @Autowired private EntityManager entityManager;

    @Test
    void 설문과_체중을_저장하고_다시_읽는다() {
        Map<String, Object> survey =
                Map.of("timesPerWeek", 3, "focusBodyParts", List.of("BACK"), "freeText", "허리");
        long id = save(MEMBER, UUID.randomUUID(), survey);
        entityManager.clear();

        AiRoutineRecommendationJob read = jobs.findById(id).orElseThrow();

        assertThat(read.getSurvey())
                .containsEntry("timesPerWeek", 3)
                .containsEntry("focusBodyParts", List.of("BACK"))
                .containsEntry("freeText", "허리");
        assertThat(read.getWeightKg()).isEqualByComparingTo("70.5");
        assertThat(read.getStatus()).isEqualTo(AiRoutineRecommendationJobStatus.PENDING);
    }

    @Test
    void 회원과_요청_키로_찾는다() {
        UUID key = UUID.randomUUID();
        long id = save(MEMBER, key, Map.of("timesPerWeek", 3));

        assertThat(jobs.findByMemberIdAndClientRequestId(MEMBER, key.toString()))
                .get()
                .extracting(AiRoutineRecommendationJob::getId)
                .isEqualTo(id);
        assertThat(jobs.findByMemberIdAndClientRequestId(OTHER, key.toString())).isEmpty();
    }

    @Test
    void 다른_회원의_작업은_찾지_않는다() {
        long id = save(MEMBER, UUID.randomUUID(), Map.of("timesPerWeek", 3));

        assertThat(jobs.findByIdAndMemberId(id, MEMBER)).isPresent();
        assertThat(jobs.findByIdAndMemberId(id, OTHER)).isEmpty();
    }

    @Test
    void 진행_중_작업_수를_회원별로_센다() {
        save(MEMBER, UUID.randomUUID(), Map.of("timesPerWeek", 3));

        assertThat(jobs.countActiveByMemberId(MEMBER)).isEqualTo(1);
        assertThat(jobs.countActiveByMemberId(OTHER)).isZero();
    }

    @Test
    void 탈퇴_회원의_작업만_지운다() {
        save(MEMBER, UUID.randomUUID(), Map.of("timesPerWeek", 3));
        long other = save(OTHER, UUID.randomUUID(), Map.of("timesPerWeek", 3));

        assertThat(jobs.deleteAllOwnedBy(MEMBER)).isEqualTo(1);

        assertThat(jobs.countActiveByMemberId(MEMBER)).isZero();
        assertThat(jobs.findById(other)).isPresent();
    }

    private long save(long memberId, UUID key, Map<String, Object> survey) {
        return jobs.saveAndFlush(
                        AiRoutineRecommendationJob.register(
                                memberId, key, survey, new BigDecimal("70.5"), NOW))
                .getId();
    }
}

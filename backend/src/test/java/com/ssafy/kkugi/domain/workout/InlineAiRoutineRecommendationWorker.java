package com.ssafy.kkugi.domain.workout;

import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommendationJobRunner;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommendationJobRunner.Outcome;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommendationWakeup;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJobLeaseRepository.ClaimedJob;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * H2 테스트용 워커(S15P31E101-807). 운영 워커의 집기는 {@code SKIP LOCKED}와 DB 시계를 쓰는 MySQL 전용 SQL이라 H2에서 돌지 않는다.
 * 이 대역은 집기만 H2에서 도는 조건부 UPDATE로 바꾸고, 실행은 운영과 같은 {@link AiRoutineRecommendationJobRunner}에 맡긴다.
 *
 * <p>등록 신호를 받으면 같은 스레드에서 대기 작업이 없어질 때까지 집고 실행한다. 다시 대기로 돌린 작업도 다시 집으므로 운영 워커의 주기 조회와 같은 결과가 난다.
 * {@link #pause()}로 멈추면 등록 신호를 무시하고, 테스트가 {@link #claim(long)}과 실행 단계를 직접 부른다.
 */
public class InlineAiRoutineRecommendationWorker implements AiRoutineRecommendationWakeup {
    /** 다시 대기로 돌린 작업까지 줍는 최대 회차. 시도 상한이 2라 넉넉하다. */
    private static final int MAX_ROUNDS = 10;

    private final JdbcTemplate jdbc;
    private final AiRoutineRecommendationJobRunner runner;
    private volatile boolean paused;

    public InlineAiRoutineRecommendationWorker(
            JdbcTemplate jdbc, AiRoutineRecommendationJobRunner runner) {
        this.jdbc = jdbc;
        this.runner = runner;
    }

    public void pause() {
        paused = true;
    }

    public void resume() {
        paused = false;
    }

    @Override
    public void wake() {
        if (!paused) {
            drain();
        }
    }

    /** 대기 작업이 없어질 때까지 집고 실행한다. */
    public void drain() {
        for (int round = 0; round < MAX_ROUNDS; round++) {
            List<Long> pending =
                    jdbc.queryForList(
                            "select id from ai_routine_recommendation_job where status = 'PENDING' order by id",
                            Long.class);
            if (pending.isEmpty()) {
                return;
            }
            for (Long id : pending) {
                ClaimedJob claimed = tryClaim(id);
                if (claimed != null) {
                    runner.run(claimed);
                }
            }
        }
    }

    /** 대기 작업 하나를 집는다. 대기 상태가 아니면 실패한다. */
    public ClaimedJob claim(long jobId) {
        ClaimedJob claimed = tryClaim(jobId);
        if (claimed == null) {
            throw new IllegalStateException("대기 중인 작업이 아니다: " + jobId);
        }
        return claimed;
    }

    /** 집고 바로 실행한다. */
    public Outcome claimAndRun(long jobId) {
        return runner.run(claim(jobId));
    }

    private ClaimedJob tryClaim(long jobId) {
        String token = UUID.randomUUID().toString();
        // 조건부 UPDATE 한 번이라 두 스레드가 같은 작업을 집지 않는다
        int changed =
                jdbc.update(
                        "update ai_routine_recommendation_job set status = 'RUNNING', lease_token = ?,"
                                + " lease_until = ?, attempts = attempts + 1"
                                + " where id = ? and status = 'PENDING'",
                        token,
                        LocalDateTime.now().plusSeconds(90),
                        jobId);
        if (changed == 0) {
            return null;
        }
        Map<String, Object> row =
                jdbc.queryForMap(
                        "select member_id, attempts from ai_routine_recommendation_job where id = ?",
                        jobId);
        return new ClaimedJob(
                jobId,
                ((Number) row.get("member_id")).longValue(),
                token,
                ((Number) row.get("attempts")).intValue(),
                false);
    }
}

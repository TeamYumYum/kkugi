package com.ssafy.kkugi.domain.workout.infrastructure;

import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJob;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJobLeaseRepository;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * MySQL로 작업의 상태 전이를 한다(S15P31E101-807). JdbcTemplate은 JPA와 같은 트랜잭션의 연결을 쓴다.
 *
 * <p>끝내기와 다시 대기로는 모두 {@code WHERE id = ? AND lease_token = ? AND status = 'RUNNING'} 조건의 UPDATE 한
 * 번이다. 임대를 잃은 워커는 바뀐 행 0개를 받는다(플랜 결정 8).
 */
@Component
public class JdbcAiRoutineRecommendationJobLeaseRepository
        implements AiRoutineRecommendationJobLeaseRepository {

    /** 끝나면 비우는 칸. 설문과 체중은 건강 정보일 수 있어 남기지 않는다(플랜 결정 10). */
    private static final String CLEAR_ON_FINISH =
            "survey = NULL, weight_kg = NULL, lease_token = NULL, lease_until = NULL";

    private final JdbcTemplate jdbc;

    public JdbcAiRoutineRecommendationJobLeaseRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public ClaimResult claim(int limit, Duration lease, LocalDateTime now) {
        if (limit <= 0 || lease == null || lease.isNegative() || lease.isZero() || now == null) {
            throw new IllegalArgumentException("작업 집기 값이 올바르지 않다");
        }
        requireTransaction();
        // 다른 워커가 잠근 행은 기다리지 않고 건너뛴다. 이 트랜잭션이 끝날 때까지 고른 행은 이쪽만 쥔다
        List<Candidate> candidates =
                jdbc.query(
                        "select id, member_id, status, attempts from ai_routine_recommendation_job"
                                + " where status = 'PENDING'"
                                + " or (status = 'RUNNING' and lease_until < NOW(6))"
                                + " order by id limit ? for update skip locked",
                        (rs, row) ->
                                new Candidate(
                                        rs.getLong("id"),
                                        rs.getLong("member_id"),
                                        "RUNNING".equals(rs.getString("status")),
                                        rs.getInt("attempts")),
                        limit);
        long leaseMicros = lease.toNanos() / 1_000;
        List<ClaimedJob> claimed = new ArrayList<>();
        List<Long> exhausted = new ArrayList<>();
        for (Candidate candidate : candidates) {
            if (candidate.attempts() >= AiRoutineRecommendationJob.MAX_ATTEMPTS) {
                jdbc.update(
                        "update ai_routine_recommendation_job set status = 'FAILED',"
                                + " failure_code = ?, finished_at = ?, "
                                + CLEAR_ON_FINISH
                                + " where id = ?",
                        AiRoutineRecommendationJob.UNAVAILABLE,
                        now,
                        candidate.id());
                exhausted.add(candidate.id());
                continue;
            }
            String token = UUID.randomUUID().toString();
            jdbc.update(
                    "update ai_routine_recommendation_job set status = 'RUNNING', lease_token = ?,"
                            + " lease_until = NOW(6) + INTERVAL ? MICROSECOND,"
                            + " attempts = attempts + 1 where id = ?",
                    token,
                    leaseMicros,
                    candidate.id());
            claimed.add(
                    new ClaimedJob(
                            candidate.id(),
                            candidate.memberId(),
                            token,
                            candidate.attempts() + 1,
                            candidate.running()));
        }
        return new ClaimResult(List.copyOf(claimed), List.copyOf(exhausted));
    }

    @Override
    public int succeed(
            long jobId,
            String leaseToken,
            long recommendationId,
            String comment,
            LocalDateTime finishedAt) {
        if (leaseToken == null || finishedAt == null) {
            throw new IllegalArgumentException("작업 완료 값이 올바르지 않다");
        }
        requireTransaction();
        return jdbc.update(
                "update ai_routine_recommendation_job set status = 'SUCCEEDED',"
                        + " recommendation_id = ?, comment = ?, failure_code = NULL,"
                        + " finished_at = ?, "
                        + CLEAR_ON_FINISH
                        + " where id = ? and lease_token = ? and status = 'RUNNING'",
                recommendationId,
                comment,
                finishedAt,
                jobId,
                leaseToken);
    }

    @Override
    public int fail(long jobId, String leaseToken, String failureCode, LocalDateTime finishedAt) {
        if (leaseToken == null
                || failureCode == null
                || failureCode.isBlank()
                || finishedAt == null) {
            throw new IllegalArgumentException("작업 실패 값이 올바르지 않다");
        }
        requireTransaction();
        return jdbc.update(
                "update ai_routine_recommendation_job set status = 'FAILED',"
                        + " failure_code = ?, finished_at = ?, "
                        + CLEAR_ON_FINISH
                        + " where id = ? and lease_token = ? and status = 'RUNNING'",
                failureCode,
                finishedAt,
                jobId,
                leaseToken);
    }

    @Override
    public int release(long jobId, String leaseToken) {
        if (leaseToken == null) {
            throw new IllegalArgumentException("임대 토큰이 없다");
        }
        requireTransaction();
        return jdbc.update(
                "update ai_routine_recommendation_job set status = 'PENDING',"
                        + " lease_token = NULL, lease_until = NULL"
                        + " where id = ? and lease_token = ? and status = 'RUNNING'",
                jobId,
                leaseToken);
    }

    @Override
    public int releaseUncounted(long jobId, String leaseToken) {
        if (leaseToken == null) {
            throw new IllegalArgumentException("임대 토큰이 없다");
        }
        requireTransaction();
        return jdbc.update(
                "update ai_routine_recommendation_job set status = 'PENDING',"
                        + " lease_token = NULL, lease_until = NULL,"
                        + " attempts = GREATEST(attempts - 1, 0)"
                        + " where id = ? and lease_token = ? and status = 'RUNNING'",
                jobId,
                leaseToken);
    }

    @Override
    public int deleteFinishedBefore(LocalDateTime cutoff) {
        if (cutoff == null) {
            throw new IllegalArgumentException("정리 기준 시각이 없다");
        }
        requireTransaction();
        return jdbc.update(
                "delete from ai_routine_recommendation_job"
                        + " where finished_at < ? and status in ('SUCCEEDED', 'FAILED')",
                cutoff);
    }

    private static void requireTransaction() {
        if (!TransactionSynchronizationManager.isActualTransactionActive()) {
            throw new IllegalStateException("작업 상태 전이는 호출하는 쪽의 트랜잭션 안에서 해야 한다");
        }
    }

    private record Candidate(long id, long memberId, boolean running, int attempts) {}
}

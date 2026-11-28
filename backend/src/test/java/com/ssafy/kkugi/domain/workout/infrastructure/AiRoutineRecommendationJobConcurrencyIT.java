package com.ssafy.kkugi.domain.workout.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendation;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendation.StoredExercise;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendation.StoredRoutine;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJob;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJobLeaseRepository;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJobLeaseRepository.ClaimResult;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJobLeaseRepository.ClaimedJob;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJobRepository;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationRepository;
import com.ssafy.kkugi.domain.workout.model.BodyPart;
import com.ssafy.kkugi.domain.workout.model.ExerciseRecordType;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.TimeUnit;
import java.util.function.IntSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

/**
 * 플랜 S15P31E101-807 T10-T13을 저장소 수준에서 본다. {@code SKIP LOCKED}, 생성 열의 유일 키, DB 시계 임대는 H2가 운영과 같게
 * 처리하지 않으므로 Flyway 마이그레이션을 적용한 MySQL 8.4에서 돌린다.
 *
 * <p>Docker가 필요하므로 기본 빌드에서 빼고 {@code ./gradlew mysqlTest}로 돌린다.
 */
@Tag("mysql")
@Testcontainers
@SpringBootTest
@TestPropertySource(
        properties = {"spring.flyway.enabled=true", "spring.jpa.hibernate.ddl-auto=none"})
class AiRoutineRecommendationJobConcurrencyIT {

    @Container @ServiceConnection
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");

    private static final long A = 98_071L;
    private static final long B = 98_072L;
    private static final long C = 98_073L;
    private static final Duration LEASE = Duration.ofSeconds(90);
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 27, 10, 0);
    private static final Map<String, Object> SURVEY =
            Map.of("timesPerWeek", 3, "freeText", "무릎 수술을 했다");

    @Autowired private AiRoutineRecommendationJobRepository jobs;
    @Autowired private AiRoutineRecommendationJobLeaseRepository leases;
    @Autowired private AiRoutineRecommendationRepository recommendations;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private TransactionTemplate tx;

    @AfterEach
    void cleanUp() {
        jdbc.update("delete from ai_routine_recommendation_job");
        jdbc.update("delete from ai_routine_recommendation where member_id in (?, ?, ?)", A, B, C);
    }

    @Test
    void 두_워커가_동시에_집어도_한_작업은_한쪽만_받는다() throws Exception {
        // T10. 두 트랜잭션이 집은 뒤 커밋하기 전에 서로를 기다린다. 잠긴 행은 건너뛰므로 기다림 없이 서로 다른 행을 받는다
        List<Long> registered = List.of(register(A), register(B), register(C));
        CyclicBarrier start = new CyclicBarrier(2);
        CyclicBarrier beforeCommit = new CyclicBarrier(2);

        CompletableFuture<ClaimResult> first =
                CompletableFuture.supplyAsync(() -> claimHolding(2, start, beforeCommit));
        CompletableFuture<ClaimResult> second =
                CompletableFuture.supplyAsync(() -> claimHolding(2, start, beforeCommit));

        List<ClaimedJob> claimed = new ArrayList<>();
        claimed.addAll(first.get(20, TimeUnit.SECONDS).claimed());
        claimed.addAll(second.get(20, TimeUnit.SECONDS).claimed());

        assertThat(claimed)
                .extracting(ClaimedJob::id)
                .containsExactlyInAnyOrderElementsOf(registered);
        assertThat(claimed).allSatisfy(job -> assertThat(job.attempts()).isEqualTo(1));
        assertThat(claimed).noneMatch(ClaimedJob::resumed);
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from ai_routine_recommendation_job"
                                        + " where status = 'RUNNING' and attempts = 1"
                                        + " and lease_until > NOW(6)",
                                Long.class))
                .isEqualTo(3L);
    }

    @Test
    void 임대가_끝나지_않은_RUNNING은_다시_집지_않는다() {
        // T11 전제. 임대가 살아 있는 동안에는 다른 워커가 이어받지 않는다
        long id = register(A);
        assertThat(claim().claimed()).extracting(ClaimedJob::id).containsExactly(id);

        ClaimResult again = claim();

        assertThat(again.claimed()).isEmpty();
        assertThat(again.exhaustedIds()).isEmpty();
    }

    @Test
    void 임대가_끝난_작업을_이어받으면_시도가_늘고_상한이면_FAILED로_끝낸다() {
        // T11
        long id = register(A);
        ClaimedJob firstClaim = claim().claimed().getFirst();
        expireLease(id);

        ClaimedJob resumed = claim().claimed().getFirst();

        assertThat(resumed.id()).isEqualTo(id);
        assertThat(resumed.resumed()).isTrue();
        assertThat(resumed.attempts()).isEqualTo(2);
        assertThat(resumed.leaseToken()).isNotEqualTo(firstClaim.leaseToken());
        assertThat(row(id).get("attempts")).isEqualTo(2);

        // 두 번째 임대도 끝났다. 시도가 상한이라 실행하지 않고 끝낸다
        expireLease(id);
        ClaimResult exhausted = claim();

        assertThat(exhausted.claimed()).isEmpty();
        assertThat(exhausted.exhaustedIds()).containsExactly(id);
        Map<String, Object> row = row(id);
        assertThat(row.get("status")).isEqualTo("FAILED");
        assertThat(row.get("failure_code")).isEqualTo(AiRoutineRecommendationJob.UNAVAILABLE);
        assertThat(row.get("attempts")).isEqualTo(2);
        assertFinishedCleared(row);
    }

    @Test
    void 임대를_잃은_워커의_끝내기는_바뀐_행이_0이다() {
        // T12. 워커 A의 임대가 끝나 워커 B가 이어받았고, A가 뒤늦게 끝내려 한다
        long id = register(A);
        String tokenA = claim().claimed().getFirst().leaseToken();
        expireLease(id);
        String tokenB = claim().claimed().getFirst().leaseToken();
        long recommendationA = saveRecommendation(1);
        long recommendationB = saveRecommendation(2);

        assertThat(write(() -> leases.succeed(id, tokenA, recommendationA, "A", NOW))).isZero();
        assertThat(write(() -> leases.fail(id, tokenA, "ANY", NOW))).isZero();
        assertThat(write(() -> leases.release(id, tokenA))).isZero();
        assertThat(row(id).get("status")).isEqualTo("RUNNING");
        assertThat(row(id).get("lease_token")).isEqualTo(tokenB);

        assertThat(write(() -> leases.succeed(id, tokenB, recommendationB, "B 설명", NOW)))
                .isEqualTo(1);

        Map<String, Object> row = row(id);
        assertThat(row.get("status")).isEqualTo("SUCCEEDED");
        assertThat(((Number) row.get("recommendation_id")).longValue()).isEqualTo(recommendationB);
        assertThat(row.get("comment")).isEqualTo("B 설명");
        assertFinishedCleared(row);
        // 끝난 뒤에는 어느 토큰으로도 다시 바꿀 수 없다
        assertThat(write(() -> leases.fail(id, tokenB, "ANY", NOW))).isZero();
    }

    @Test
    void 다시_대기로_돌리면_시도_수를_두고_다시_집힌다() {
        // 재시도용. 같은 토큰이면 PENDING으로 돌리고 임대를 비운다
        long id = register(A);
        String token = claim().claimed().getFirst().leaseToken();

        assertThat(write(() -> leases.release(id, token))).isEqualTo(1);

        Map<String, Object> row = row(id);
        assertThat(row.get("status")).isEqualTo("PENDING");
        assertThat(row.get("lease_token")).isNull();
        assertThat(row.get("lease_until")).isNull();
        assertThat(row.get("attempts")).isEqualTo(1);
        assertThat(row.get("survey")).isNotNull();
        ClaimedJob again = claim().claimed().getFirst();
        assertThat(again.attempts()).isEqualTo(2);
        assertThat(again.resumed()).isFalse();
    }

    @Test
    void 시도를_세지_않는_release는_시도_수를_1_되돌리고_다시_집힌다() {
        // 종료 release. 서버 사정으로 끊긴 시도라 세지 않는다(플랜 7장 2026-11-28)
        long id = register(A);
        String token = claim().claimed().getFirst().leaseToken();
        assertThat(row(id).get("attempts")).isEqualTo(1);

        assertThat(write(() -> leases.releaseUncounted(id, token))).isEqualTo(1);

        Map<String, Object> row = row(id);
        assertThat(row.get("status")).isEqualTo("PENDING");
        assertThat(row.get("lease_token")).isNull();
        assertThat(row.get("lease_until")).isNull();
        assertThat(row.get("attempts")).isEqualTo(0);
        assertThat(row.get("survey")).isNotNull();
        ClaimResult again = claim();
        assertThat(again.exhaustedIds()).isEmpty();
        assertThat(again.claimed()).extracting(ClaimedJob::id).containsExactly(id);
        assertThat(again.claimed().getFirst().attempts()).isEqualTo(1);
    }

    @Test
    void 종료로_돌린_두_번째_시도는_한_번_더_실행된다() {
        // 리뷰 R2 F2. 첫 시도가 AI 실패로 세는 release를 받고, 두 번째 시도 중에 종료 release된다
        long id = register(A);
        String first = claim().claimed().getFirst().leaseToken();
        assertThat(write(() -> leases.release(id, first))).isEqualTo(1);
        ClaimedJob second = claim().claimed().getFirst();
        assertThat(second.attempts()).isEqualTo(2);
        assertThat(row(id).get("status")).isEqualTo("RUNNING");

        assertThat(write(() -> leases.releaseUncounted(id, second.leaseToken()))).isEqualTo(1);

        assertThat(row(id).get("attempts")).isEqualTo(1);
        ClaimResult next = claim();
        assertThat(next.exhaustedIds()).isEmpty();
        assertThat(next.claimed()).extracting(ClaimedJob::id).containsExactly(id);
        assertThat(next.claimed().getFirst().attempts()).isEqualTo(2);
        assertThat(row(id).get("status")).isEqualTo("RUNNING");
    }

    @Test
    void 임대를_잃은_쪽의_시도를_세지_않는_release는_0행이고_시도_수가_그대로다() {
        // 워커 A의 임대가 끝나 B가 이어받았다. A가 뒤늦게 종료 release한다
        long id = register(A);
        String tokenA = claim().claimed().getFirst().leaseToken();
        expireLease(id);
        String tokenB = claim().claimed().getFirst().leaseToken();
        assertThat(row(id).get("attempts")).isEqualTo(2);

        assertThat(write(() -> leases.releaseUncounted(id, tokenA))).isZero();

        Map<String, Object> row = row(id);
        assertThat(row.get("status")).isEqualTo("RUNNING");
        assertThat(row.get("lease_token")).isEqualTo(tokenB);
        assertThat(row.get("attempts")).isEqualTo(2);
    }

    @Test
    void 시도_수가_0이면_시도를_세지_않는_release도_0_아래로_내리지_않는다() {
        // 시도 수 0인 RUNNING은 정상 흐름에서 생기지 않는다. 하한만 본다
        long id = register(A);
        String token = claim().claimed().getFirst().leaseToken();
        jdbc.update("update ai_routine_recommendation_job set attempts = 0 where id = ?", id);

        assertThat(write(() -> leases.releaseUncounted(id, token))).isEqualTo(1);

        assertThat(row(id).get("attempts")).isEqualTo(0);
        assertThat(row(id).get("status")).isEqualTo("PENDING");
    }

    @Test
    void 같은_회원이_서로_다른_요청을_동시에_넣어도_진행_중은_하나다() throws Exception {
        // T13. 생성 열 active_member_id의 유일 키가 둘째 INSERT를 막는다
        CyclicBarrier start = new CyclicBarrier(2);
        CompletableFuture<Boolean> first = CompletableFuture.supplyAsync(() -> insertAt(start));
        CompletableFuture<Boolean> second = CompletableFuture.supplyAsync(() -> insertAt(start));

        List<Boolean> outcomes =
                List.of(first.get(20, TimeUnit.SECONDS), second.get(20, TimeUnit.SECONDS));

        assertThat(outcomes).containsExactlyInAnyOrder(true, false);
        assertThat(jobs.countActiveByMemberId(A)).isEqualTo(1);

        // 끝난 뒤에는 새 요청을 넣을 수 있다
        long active =
                jdbc.queryForObject(
                        "select id from ai_routine_recommendation_job where member_id = ?",
                        Long.class,
                        A);
        String token = claim().claimed().getFirst().leaseToken();
        assertThat(write(() -> leases.fail(active, token, "ANY", NOW))).isEqualTo(1);
        assertThat(row(active).get("active_member_id")).isNull();

        register(A);
        assertThat(jobs.countActiveByMemberId(A)).isEqualTo(1);
        assertThat(jobs.count()).isEqualTo(2);
    }

    @Test
    void 같은_요청_키는_진행_중이_끝나도_다시_넣을_수_없다() {
        // 멱등 등록. (member_id, client_request_id) 유일 키
        UUID key = UUID.randomUUID();
        long id = register(A, key);
        String token = claim().claimed().getFirst().leaseToken();
        write(() -> leases.fail(id, token, "ANY", NOW));

        assertThatThrownBy(() -> register(A, key))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(jobs.findByMemberIdAndClientRequestId(A, key.toString()))
                .get()
                .extracting(AiRoutineRecommendationJob::getId)
                .isEqualTo(id);
    }

    @Test
    void 끝난_지_기준보다_오래된_작업만_지운다() {
        // 정리. 끝난 시각이 기준 이전인 행만 지우고, 진행 중 행은 남긴다
        long old = finishedAt(A, NOW.minusDays(8));
        long recent = finishedAt(B, NOW.minusDays(6));
        long active = register(C);

        int deleted = write(() -> leases.deleteFinishedBefore(NOW.minusDays(7)));

        assertThat(deleted).isEqualTo(1);
        assertThat(jobs.findById(old)).isEmpty();
        assertThat(jobs.findById(recent)).isPresent();
        assertThat(jobs.findById(active)).isPresent();
    }

    @Test
    void 트랜잭션_밖에서_부르면_거절한다() {
        assertThatThrownBy(() -> leases.claim(1, LEASE, NOW))
                .isInstanceOf(IllegalStateException.class);
    }

    private int write(IntSupplier change) {
        Integer changed = tx.execute(s -> change.getAsInt());
        return changed == null ? 0 : changed;
    }

    private ClaimResult claim() {
        return tx.execute(s -> leases.claim(10, LEASE, NOW));
    }

    private ClaimResult claimHolding(int limit, CyclicBarrier start, CyclicBarrier beforeCommit) {
        return tx.execute(
                s -> {
                    await(start);
                    ClaimResult result = leases.claim(limit, LEASE, NOW);
                    await(beforeCommit);
                    return result;
                });
    }

    private boolean insertAt(CyclicBarrier start) {
        await(start);
        try {
            register(A);
            return true;
        } catch (DataIntegrityViolationException e) {
            return false;
        }
    }

    private long register(long memberId) {
        return register(memberId, UUID.randomUUID());
    }

    private long register(long memberId, UUID key) {
        return jobs.saveAndFlush(
                        AiRoutineRecommendationJob.register(
                                memberId, key, SURVEY, new BigDecimal("70.50"), NOW))
                .getId();
    }

    private long finishedAt(long memberId, LocalDateTime finishedAt) {
        long id = register(memberId);
        String token =
                claim().claimed().stream()
                        .filter(job -> job.id() == id)
                        .findFirst()
                        .orElseThrow()
                        .leaseToken();
        write(() -> leases.fail(id, token, "ANY", finishedAt));
        return id;
    }

    private void expireLease(long id) {
        jdbc.update(
                "update ai_routine_recommendation_job"
                        + " set lease_until = NOW(6) - INTERVAL 1 SECOND where id = ?",
                id);
    }

    private long saveRecommendation(int ordinal) {
        return recommendations
                .saveAndFlush(
                        AiRoutineRecommendation.create(
                                A,
                                LocalDate.of(2026, 11, 23),
                                ordinal,
                                List.of(
                                        new StoredRoutine(
                                                "전신",
                                                3,
                                                List.of(
                                                        new StoredExercise(
                                                                1L,
                                                                BodyPart.LOWER_BODY,
                                                                ExerciseRecordType.WEIGHT_REPS,
                                                                3,
                                                                10,
                                                                null,
                                                                60)))),
                                false,
                                NOW))
                .getId();
    }

    private Map<String, Object> row(long id) {
        return jdbc.queryForMap("select * from ai_routine_recommendation_job where id = ?", id);
    }

    private static void assertFinishedCleared(Map<String, Object> row) {
        assertThat(row.get("survey")).isNull();
        assertThat(row.get("weight_kg")).isNull();
        assertThat(row.get("lease_token")).isNull();
        assertThat(row.get("lease_until")).isNull();
        assertThat(row.get("finished_at")).isNotNull();
        assertThat(row.get("active_member_id")).isNull();
    }

    private static void await(CyclicBarrier barrier) {
        try {
            barrier.await(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}

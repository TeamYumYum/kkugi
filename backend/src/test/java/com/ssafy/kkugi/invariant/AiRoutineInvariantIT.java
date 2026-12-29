package com.ssafy.kkugi.invariant;

import com.ssafy.kkugi.domain.member.application.MemberWithdrawer;
import com.ssafy.kkugi.domain.payment.application.PaymentConfirmService;
import com.ssafy.kkugi.domain.payment.application.PaymentOrderService;
import com.ssafy.kkugi.domain.payment.model.PaymentProduct;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommendationJobService;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Experience;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Goal;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.SessionLength;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Style;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender.Survey;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class AiRoutineInvariantIT extends World {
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
                    SessionLength.FROM_30_TO_45,
                    Experience.NONE,
                    null);

    /** 실행하는 사이에 끝나 버리는 임대. */
    private static final Duration SHORT = Duration.ofNanos(1_000);

    private static final Duration LONG = Duration.ofSeconds(90);

    @Autowired AiRoutineRecommendationJobService jobs;
    @Autowired PaymentOrderService orders;
    @Autowired PaymentConfirmService confirms;
    @Autowired MemberWithdrawer withdrawer;

    private void register(UUID id) {
        jobs.register(A, id, SURVEY, new BigDecimal("60"));
    }

    private Action register(String name, UUID id) {
        return act(name, () -> register(id));
    }

    private Action worker(Duration lease) {
        return act("워커", () -> work(lease));
    }

    /** 이번 주 추천을 {@code used}개 쓰고 이용권을 {@code passCount}회 가진 회원. */
    private void seed(int used, boolean withPasses) {
        onboarded(A);
        if (withPasses) {
            String order =
                    orders.create(A, UUID.randomUUID(), PaymentProduct.AI_ROUTINE_5).orderNo();
            long price = PaymentProduct.AI_ROUTINE_5.getAmount();
            confirms.confirm(A, order, "key", price);
            drain();
            outside(() -> gateway.approve("key", order, price));
        }
        for (int i = 0; i < used; i++) {
            register(UUID.randomUUID());
            work(LONG);
        }
    }

    private void broken() {
        outside(() -> recommender.down = true);
    }

    @Test
    void registerTwice() {
        seed(4, true);
        UUID same = UUID.randomUUID();
        explore("무료 1회 남음: 등록 × 같은 등록", register("등록", same), register("등록", same));
        explore(
                "무료 1회 남음: 등록 × 다른 등록",
                register("등록1", UUID.randomUUID()),
                register("등록2", UUID.randomUUID()));
    }

    @Test
    void registerTwiceWithPasses() {
        seed(5, true);
        UUID same = UUID.randomUUID();
        explore("이용권만 남음: 등록 × 같은 등록", register("등록", same), register("등록", same));
        explore(
                "이용권만 남음: 등록 × 다른 등록",
                register("등록1", UUID.randomUUID()),
                register("등록2", UUID.randomUUID()));
    }

    @Test
    void registerAgainstWorker() {
        seed(4, true);
        register(UUID.randomUUID());
        explore("무료 마지막 작업 실행 × 새 등록", worker(LONG), register("등록", UUID.randomUUID()));
    }

    @Test
    void workersOnFreeJob() {
        seed(4, false);
        register(UUID.randomUUID());
        explore("무료 작업: 워커 × 임대가 끝난 뒤의 워커", worker(SHORT), worker(SHORT));
    }

    @Test
    void workersOnPaidJob() {
        seed(5, true);
        register(UUID.randomUUID());
        explore("이용권 작업: 워커 × 임대가 끝난 뒤의 워커", worker(SHORT), worker(SHORT));
    }

    @Test
    void failingWorkers() {
        seed(5, true);
        register(UUID.randomUUID());
        broken();
        explore("AI 장애 때 이용권 작업: 워커 × 워커", worker(SHORT), worker(SHORT));
    }

    @Test
    void failingLastAttempt() {
        seed(5, true);
        register(UUID.randomUUID());
        jdbc.update(
                "update ai_routine_recommendation_job set status = 'RUNNING', attempts = 2, lease_token ="
                        + " 'old', lease_until = now(6) - interval 1 minute where status = 'PENDING'");
        explore("시도를 다 쓴 작업: 워커 × 워커", worker(SHORT), worker(SHORT));
    }

    @Test
    void registerAgainstFailure() {
        seed(5, true);
        register(UUID.randomUUID());
        jdbc.update(
                "update ai_routine_recommendation_job set attempts = 1 where status = 'PENDING'");
        broken();
        explore("이용권 작업 실패 × 새 등록", worker(LONG), register("등록", UUID.randomUUID()));
    }

    @Test
    void grantAgainstUse() {
        seed(5, true);
        String second = orders.create(A, UUID.randomUUID(), PaymentProduct.AI_ROUTINE_5).orderNo();
        long price = PaymentProduct.AI_ROUTINE_5.getAmount();
        confirms.confirm(A, second, "key2", price);
        String first =
                jdbc.queryForObject(
                        "select order_no from payment_order where payment_key = 'key'",
                        String.class);
        outside(
                () -> {
                    gateway.approve("key", first, price);
                    gateway.approve("key2", second, price);
                });
        keepPending = true;
        explore(
                "이용권 지급 × 이용권 사용",
                deliver("지급", "workout.ai-routine-pass%"),
                register("등록", UUID.randomUUID()));
    }

    @Test
    void withdrawal() {
        seed(5, true);
        Action withdraw = act("탈퇴", () -> withdrawer.withdraw(A));
        explore("추천 등록 × 탈퇴", register("등록", UUID.randomUUID()), withdraw);
        register(UUID.randomUUID());
        explore("추천 작업 실행 × 탈퇴", worker(LONG), withdraw);
    }
}

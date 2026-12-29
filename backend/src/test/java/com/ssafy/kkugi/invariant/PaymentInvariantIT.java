package com.ssafy.kkugi.invariant;

import com.ssafy.kkugi.domain.member.application.MemberWithdrawer;
import com.ssafy.kkugi.domain.payment.application.PaymentConfirmService;
import com.ssafy.kkugi.domain.payment.application.PaymentOrderService;
import com.ssafy.kkugi.domain.payment.application.PaymentWebhookService;
import com.ssafy.kkugi.domain.payment.model.PaymentProduct;
import com.ssafy.kkugi.invariant.InvariantConfig.Gateway.Fault;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class PaymentInvariantIT extends World {
    private static final long PRICE = PaymentProduct.AI_ROUTINE_5.getAmount();

    @Autowired PaymentOrderService orders;
    @Autowired PaymentConfirmService confirms;
    @Autowired PaymentWebhookService webhooks;
    @Autowired MemberWithdrawer withdrawer;

    private String order;

    private void ready() {
        // 결제 작업끼리는 시계와 결제사도 함께 쓴다
        reduce = false;
        onboarded(A);
        order = orders.create(A, UUID.randomUUID(), PaymentProduct.AI_ROUTINE_5).orderNo();
    }

    /** 결제사는 승인했는데 우리는 결과를 모르는 주문. */
    private void unknown() {
        ready();
        gateway.fault = Fault.APPROVED_BUT_LOST;
        confirms.confirm(A, order, "key", PRICE);
        outside(() -> gateway.approve("key", order, PRICE));
    }

    private Action confirm(String key) {
        return act("승인 " + key, () -> confirms.confirm(A, order, key, PRICE));
    }

    private Action recover(Duration later) {
        return act(
                "복구 " + later,
                () -> {
                    clock.advance(later);
                    recovery.recoverDue();
                });
    }

    private Action reconcile() {
        return act(
                "대사",
                () -> {
                    LocalDateTime now = LocalDateTime.now(SEOUL);
                    reconciliation.reconcile(now.minusDays(1), now.plusDays(1));
                });
    }

    private Action webhook() {
        return act("웹훅", () -> webhooks.receive(order.getBytes(), "s", "t"));
    }

    private Action withdraw() {
        return act("탈퇴", () -> withdrawer.withdraw(A));
    }

    private void lose() {
        outside(() -> gateway.fault = Fault.APPROVED_BUT_LOST);
    }

    @Test
    void confirmTwice() {
        ready();
        explore("승인 × 같은 승인", confirm("key"), confirm("key"));
    }

    @Test
    void confirmWithAnotherKey() {
        ready();
        explore("승인 × 다른 결제 키의 승인", confirm("key"), confirm("other"));
    }

    @Test
    void lostConfirmTwice() {
        ready();
        lose();
        explore("응답을 잃은 승인 × 같은 승인", confirm("key"), confirm("key"));
    }

    @Test
    void confirmAndRecovery() {
        ready();
        explore("승인 × 1분 뒤 복구", confirm("key"), recover(Duration.ofSeconds(61)));
    }

    @Test
    void lostConfirmAndRecovery() {
        ready();
        lose();
        explore("응답을 잃은 승인 × 1분 뒤 복구", confirm("key"), recover(Duration.ofSeconds(61)));
    }

    @Test
    void confirmAndGiveUp() {
        ready();
        explore("승인 × 36분 뒤 복구", confirm("key"), recover(Duration.ofMinutes(36)));
    }

    @Test
    void confirmAndReconcile() {
        ready();
        explore("승인 × 대사", confirm("key"), reconcile());
    }

    @Test
    void confirmAndWebhook() {
        ready();
        explore("승인 × 웹훅", confirm("key"), webhook());
    }

    @Test
    void recoverTwice() {
        unknown();
        explore("복구 × 복구", recover(Duration.ofSeconds(61)), recover(Duration.ofSeconds(61)));
    }

    @Test
    void recoverAndReconcile() {
        unknown();
        explore("복구 × 대사", recover(Duration.ofSeconds(61)), reconcile());
    }

    @Test
    void recoverAndWebhook() {
        unknown();
        explore("복구 × 웹훅", recover(Duration.ofSeconds(61)), webhook());
    }

    @Test
    void reconcileTwice() {
        unknown();
        explore("대사 × 대사", reconcile(), reconcile());
    }

    @Test
    void reconcileAndWebhook() {
        unknown();
        explore("대사 × 웹훅", reconcile(), webhook());
    }

    @Test
    void createTwice() {
        onboarded(A);
        UUID id = UUID.randomUUID();
        Action create = act("주문", () -> orders.create(A, id, PaymentProduct.AI_ROUTINE_5));
        explore("주문 × 같은 주문", create, create);
    }

    @Test
    void grantTwice() {
        ready();
        reduce = true;
        confirms.confirm(A, order, "key", PRICE);
        String second = orders.create(A, UUID.randomUUID(), PaymentProduct.AI_ROUTINE_5).orderNo();
        confirms.confirm(A, second, "key2", PRICE);
        keepPending = true;
        long first = pending().get(0);
        long next = pending().get(1);
        outside(
                () -> {
                    gateway.approve("key", order, PRICE);
                    gateway.approve("key2", second, PRICE);
                });
        explore(
                "이용권 지급 × 같은 지급",
                act("지급", () -> pump.deliver(java.util.List.of(first), 1)),
                act("지급", () -> pump.deliver(java.util.List.of(first), 1)));
        explore(
                "이용권 지급 × 다른 주문의 지급",
                act("지급", () -> pump.deliver(java.util.List.of(first), 1)),
                act("지급2", () -> pump.deliver(java.util.List.of(next), 1)));
        explore(
                "이용권 지급 × 탈퇴",
                act("지급", () -> pump.deliver(java.util.List.of(first), 1)),
                withdraw());
    }

    @Test
    void withdrawAndConfirm() {
        ready();
        reduce = true;
        explore("승인 × 탈퇴", confirm("key"), withdraw());
    }

    @Test
    void withdrawAndRecovery() {
        unknown();
        reduce = true;
        explore("복구 × 탈퇴", recover(Duration.ofSeconds(61)), withdraw());
    }

    @Test
    void withdrawAndReconcile() {
        unknown();
        reduce = true;
        explore("대사 × 탈퇴", reconcile(), withdraw());
    }
}

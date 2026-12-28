package com.ssafy.kkugi.domain.payment.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.payment.PaymentFixtures;
import com.ssafy.kkugi.domain.payment.application.PaymentReconciliationService.Report;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** 결제 플랜 T12. 결제사 거래와 원장의 네 가지 불일치를 정상 거래와 섞어 본다. */
class PaymentReconciliationTest extends PaymentFixtures {

    @Test
    void 정상_거래만_있으면_불일치가_없다() {
        for (int i = 0; i < 3; i++) {
            pay(A);
        }

        assertThat(reconcile()).isEqualTo(new Report(true, 3, 0, 0));
        assertThat(issues()).isEmpty();
    }

    @Test
    void 원장에_없는_승인은_주문과_맞으면_확정하고_이용권을_준다() {
        // 주문을 만든 뒤 승인만 결제사에 남은 경우다. 복구와 웹훅이 모두 놓쳤다고 본다
        String orderNo = order(A).orderNo();
        TOSS.approveOutside(orderNo, PRICE);

        Report first = reconcile();
        Report second = reconcile();

        assertThat(first.repaired()).isEqualTo(1);
        assertThat(second).isEqualTo(new Report(true, 1, 0, 0));
        assertThat(orderStatus(orderNo)).isEqualTo("PAID");
        assertThat(ledgerRows()).isEqualTo(1);
        assertThat(passes(A)).isEqualTo(5);
        assertThat(issues()).containsExactly(Map.entry("INTERNAL_MISSING", true));
    }

    @Test
    void 실패로_닫은_주문이_승인돼_있으면_되살린다() {
        String orderNo = order(A).orderNo();
        TOSS.approveOutside(orderNo, PRICE);
        jdbc.update("update payment_order set status = 'FAILED' where order_no = ?", orderNo);

        assertThat(reconcile().repaired()).isEqualTo(1);

        assertThat(orderStatus(orderNo)).isEqualTo("PAID");
        assertThat(passes(A)).isEqualTo(5);
    }

    @Test
    void 증명되지_않는_승인은_고치지_않고_사람에게_넘긴다() {
        String wrongAmount = order(A).orderNo();
        TOSS.approveOutside(wrongAmount, 100);
        TOSS.approveOutside("unknown-order", PRICE);
        String paidTwice = pay(A);
        TOSS.approveOutside(paidTwice, PRICE);

        Report report = reconcile();

        assertThat(report.found()).isEqualTo(3);
        assertThat(report.repaired()).isZero();
        assertThat(orderStatus(wrongAmount)).isEqualTo("READY");
        assertThat(ledgerRows()).isEqualTo(1);
        assertThat(passes(A)).isEqualTo(5);
        assertThat(issues())
                .containsExactlyInAnyOrder(
                        Map.entry("INTERNAL_MISSING", false),
                        Map.entry("INTERNAL_MISSING", false),
                        Map.entry("INTERNAL_MISSING", false));
    }

    @Test
    void 네_가지_불일치를_나누고_정상_거래는_건드리지_않는다() {
        pay(A);
        String missingAtProvider = pay(A);
        TOSS.forget(missingAtProvider);
        String wrongAmount = pay(A);
        TOSS.changeAmount(wrongAmount, 100);
        String canceled = pay(A);
        TOSS.cancelOutside(paymentKey(canceled));
        TOSS.approveOutside(order(A).orderNo(), PRICE);
        Report report = reconcile();

        assertThat(report.found()).isEqualTo(4);
        assertThat(issues())
                .containsExactlyInAnyOrder(
                        Map.entry("PROVIDER_MISSING", false),
                        Map.entry("AMOUNT_MISMATCH", false),
                        Map.entry("CANCEL_MISMATCH", false),
                        Map.entry("INTERNAL_MISSING", true));
        assertThat(reconcile().found()).isZero();
    }

    /** 방금 만든 거래가 비교 구간의 안쪽에 들도록 뒤쪽을 넉넉히 잡는다. */
    private Report reconcile() {
        return reconciliation.reconcile(
                clock.now().minus(Duration.ofHours(1)), clock.now().plus(Duration.ofHours(1)));
    }

    private String pay(long member) {
        String orderNo = order(member).orderNo();
        confirms.confirm(member, orderNo, TOSS.authorize(orderNo, PRICE), PRICE);
        assertThat(orderStatus(orderNo)).isEqualTo("PAID");
        return orderNo;
    }

    private String paymentKey(String orderNo) {
        return jdbc.queryForObject(
                "select payment_key from payment_order where order_no = ?", String.class, orderNo);
    }

    private List<Map.Entry<String, Boolean>> issues() {
        return jdbc.query(
                "select issue_type, resolved_at from payment_reconciliation_issue",
                (rs, row) -> Map.entry(rs.getString(1), rs.getObject(2) != null));
    }
}

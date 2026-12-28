package com.ssafy.kkugi.domain.payment.application;

import com.ssafy.kkugi.domain.payment.model.PaymentReconciliationIssueType;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.stereotype.Component;

/** 결제 지표(ADR-0038). 게이지는 정기 작업이 갱신한다. 주문번호나 회원 ID를 태그로 쓰지 않는다. */
@Component
public class PaymentMetrics {
    static final String CONFIRM_METRIC = "kkugi.payment.confirm";
    static final String SETTLED_METRIC = "kkugi.payment.settled";
    static final String ISSUE_METRIC = "kkugi.payment.reconciliation.issues";
    static final String UNRESOLVED_METRIC = "kkugi.payment.orders.unresolved";
    static final String OPEN_ISSUES_METRIC = "kkugi.payment.reconciliation.open-issues";

    private final MeterRegistry registry;
    private final AtomicLong unresolvedOrders = new AtomicLong();
    private final AtomicLong openIssues = new AtomicLong();

    public PaymentMetrics(MeterRegistry registry) {
        this.registry = registry;
        Gauge.builder(UNRESOLVED_METRIC, unresolvedOrders, AtomicLong::get)
                .description("승인 여부를 아직 모르는 주문 수")
                .register(registry);
        Gauge.builder(OPEN_ISSUES_METRIC, openIssues, AtomicLong::get)
                .description("사람이 봐야 하는 대사 불일치 수")
                .register(registry);
    }

    /** 승인 요청의 결과(approved, rejected, unknown). */
    void confirm(String result) {
        registry.counter(CONFIRM_METRIC, "result", result).increment();
    }

    /** 결제를 확정한 경로(confirm, webhook, recovery, reconciliation). */
    void settled(PaymentSettlementSource source) {
        registry.counter(SETTLED_METRIC, "source", source.name().toLowerCase()).increment();
    }

    /** 대사가 새 불일치를 찾았다. */
    void issue(PaymentReconciliationIssueType type) {
        registry.counter(ISSUE_METRIC, "type", type.name().toLowerCase()).increment();
    }

    void unresolvedOrders(long count) {
        unresolvedOrders.set(count);
    }

    void openIssues(long count) {
        openIssues.set(count);
    }
}

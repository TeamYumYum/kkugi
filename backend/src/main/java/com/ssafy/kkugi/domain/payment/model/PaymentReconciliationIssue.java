package com.ssafy.kkugi.domain.payment.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 대사가 찾은 불일치 한 건(ADR-0038). 같은 거래의 같은 불일치는 대사를 몇 번 돌려도 한 줄이다. {@code resolvedAt}이 null이면 사람이 볼 것이
 * 남아 있다.
 */
@Entity
@Table(
        name = "payment_reconciliation_issue",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_payment_reconciliation_issue_issue_type_transaction_key",
                        columnNames = {"issue_type", "transaction_key"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PaymentReconciliationIssue {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "issue_type", nullable = false, updatable = false, length = 30)
    private PaymentReconciliationIssueType type;

    @Column(name = "transaction_key", nullable = false, updatable = false, length = 64)
    private String transactionKey;

    @Column(name = "order_no", nullable = false, updatable = false, length = 64)
    private String orderNo;

    /** 결제사 기록의 금액. 결제사에 없으면 null이다. */
    @Column(name = "provider_amount", updatable = false)
    private Long providerAmount;

    /** 내부 원장의 금액. 원장에 없으면 null이다. */
    @Column(name = "ledger_amount", updatable = false)
    private Long ledgerAmount;

    @Column(name = "detected_at", nullable = false, updatable = false)
    private LocalDateTime detectedAt;

    @Column(name = "resolved_at")
    private LocalDateTime resolvedAt;

    public static PaymentReconciliationIssue of(
            PaymentReconciliationIssueType type,
            String transactionKey,
            String orderNo,
            Long providerAmount,
            Long ledgerAmount,
            LocalDateTime detectedAt) {
        PaymentReconciliationIssue issue = new PaymentReconciliationIssue();
        issue.type = type;
        issue.transactionKey = transactionKey;
        issue.orderNo = orderNo;
        issue.providerAmount = providerAmount;
        issue.ledgerAmount = ledgerAmount;
        issue.detectedAt = detectedAt;
        return issue;
    }

    public void resolve(LocalDateTime at) {
        if (resolvedAt == null) {
            resolvedAt = at;
        }
    }
}

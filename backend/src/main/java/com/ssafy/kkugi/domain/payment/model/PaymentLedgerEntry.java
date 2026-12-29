package com.ssafy.kkugi.domain.payment.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

/** 받은 돈 한 건(ADR-0038). 추가만 하고 고치지 않는다. 주문마다 한 줄이고 결제사 거래 키도 한 번만 들어간다. 대사는 이 표를 결제사 거래와 비교한다. */
@Entity
@Immutable
@Table(
        name = "payment_ledger_entry",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_payment_ledger_entry_payment_order_id",
                    columnNames = "payment_order_id"),
            @UniqueConstraint(
                    name = "uk_payment_ledger_entry_transaction_key",
                    columnNames = "transaction_key")
        })
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PaymentLedgerEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "payment_order_id", nullable = false, updatable = false)
    private Long paymentOrderId;

    @Column(name = "order_no", nullable = false, updatable = false, length = 64)
    private String orderNo;

    @Column(name = "payment_key", nullable = false, updatable = false, length = 200)
    private String paymentKey;

    /** 결제사의 승인 거래 키. */
    @Column(name = "transaction_key", nullable = false, updatable = false, length = 64)
    private String transactionKey;

    @Column(nullable = false, updatable = false)
    private long amount;

    /** 결제사가 승인한 시각(한국 시간). */
    @Column(name = "approved_at", nullable = false, updatable = false)
    private LocalDateTime approvedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public static PaymentLedgerEntry of(
            PaymentOrder order,
            String paymentKey,
            String transactionKey,
            LocalDateTime approvedAt,
            LocalDateTime createdAt) {
        if (paymentKey == null
                || transactionKey == null
                || transactionKey.isBlank()
                || approvedAt == null
                || createdAt == null) {
            throw new IllegalArgumentException("원장 값이 올바르지 않다");
        }
        PaymentLedgerEntry entry = new PaymentLedgerEntry();
        entry.paymentOrderId = order.getId();
        entry.orderNo = order.getOrderNo();
        entry.paymentKey = paymentKey;
        entry.transactionKey = transactionKey;
        entry.amount = order.getAmount();
        entry.approvedAt = approvedAt;
        entry.createdAt = createdAt;
        return entry;
    }
}

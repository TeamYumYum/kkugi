package com.ssafy.kkugi.domain.payment.model;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

/** 대사 불일치 기록. */
public interface PaymentReconciliationIssueRepository
        extends JpaRepository<PaymentReconciliationIssue, Long> {

    Optional<PaymentReconciliationIssue> findByTypeAndTransactionKey(
            PaymentReconciliationIssueType type, String transactionKey);

    List<PaymentReconciliationIssue> findAllByTypeAndResolvedAtIsNull(
            PaymentReconciliationIssueType type);

    long countByResolvedAtIsNull();
}

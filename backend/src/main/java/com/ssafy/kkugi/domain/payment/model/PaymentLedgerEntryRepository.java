package com.ssafy.kkugi.domain.payment.model;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

/** 결제 원장. 추가와 조회만 쓴다. */
public interface PaymentLedgerEntryRepository extends JpaRepository<PaymentLedgerEntry, Long> {

    List<PaymentLedgerEntry> findAllByTransactionKeyIn(Collection<String> transactionKeys);

    List<PaymentLedgerEntry> findAllByApprovedAtGreaterThanEqualAndApprovedAtLessThan(
            LocalDateTime from, LocalDateTime to);
}

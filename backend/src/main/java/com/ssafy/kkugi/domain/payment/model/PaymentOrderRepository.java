package com.ssafy.kkugi.domain.payment.model;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * 주문의 조회와 상태 전이(ADR-0038). 전이는 모두 현재 상태를 조건으로 건 UPDATE 한 번이다. 바뀐 행이 1이면 이 호출이 전이를 가졌고, 0이면 다른 경로가
 * 먼저 바꿨다. 원장과 이벤트는 1을 받은 쪽만 쓴다.
 */
public interface PaymentOrderRepository extends JpaRepository<PaymentOrder, Long> {

    Optional<PaymentOrder> findByOrderNo(String orderNo);

    /** 회원 소유를 함께 확인한다. 다른 회원의 주문은 없는 주문과 같다. */
    Optional<PaymentOrder> findByOrderNoAndMemberId(String orderNo, Long memberId);

    Optional<PaymentOrder> findByMemberIdAndClientRequestId(Long memberId, String clientRequestId);

    boolean existsByMemberIdAndStatusIn(Long memberId, Collection<PaymentOrderStatus> statuses);

    long countByStatusIn(Collection<PaymentOrderStatus> statuses);

    /** 확인할 때가 된 미확정 주문. 오래 기다린 것부터 준다. */
    @Query(
            "select o from PaymentOrder o where o.status in :statuses and o.nextCheckAt <= :now"
                    + " order by o.nextCheckAt, o.id")
    List<PaymentOrder> findDue(
            @Param("statuses") Collection<PaymentOrderStatus> statuses,
            @Param("now") LocalDateTime now,
            Limit limit);

    /** 승인을 선점한다. {@code READY}인 주문만 {@code CONFIRMING}으로 바꾸고 결제 키를 남긴다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            "update PaymentOrder o set o.status = com.ssafy.kkugi.domain.payment.model.PaymentOrderStatus.CONFIRMING,"
                    + " o.paymentKey = :paymentKey, o.confirmRequestedAt = :now,"
                    + " o.nextCheckAt = :nextCheckAt"
                    + " where o.id = :id and o.status = com.ssafy.kkugi.domain.payment.model.PaymentOrderStatus.READY")
    int claimConfirm(
            @Param("id") Long id,
            @Param("paymentKey") String paymentKey,
            @Param("now") LocalDateTime now,
            @Param("nextCheckAt") LocalDateTime nextCheckAt);

    /** 복구할 주문을 선점한다. 읽은 뒤 다른 서버가 먼저 집었으면 횟수가 달라 0이다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            "update PaymentOrder o set o.checkCount = o.checkCount + 1,"
                    + " o.nextCheckAt = :nextCheckAt"
                    + " where o.id = :id and o.checkCount = :seenCheckCount"
                    + " and o.status in :statuses")
    int claimCheck(
            @Param("id") Long id,
            @Param("seenCheckCount") int seenCheckCount,
            @Param("statuses") Collection<PaymentOrderStatus> statuses,
            @Param("nextCheckAt") LocalDateTime nextCheckAt);

    /** 승인을 확정한다. {@code from}에 든 상태에서만 바뀐다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            "update PaymentOrder o set o.status = com.ssafy.kkugi.domain.payment.model.PaymentOrderStatus.PAID,"
                    + " o.paymentKey = :paymentKey, o.approvedAt = :approvedAt,"
                    + " o.nextCheckAt = null, o.failureCode = null"
                    + " where o.id = :id and o.status in :from")
    int markPaid(
            @Param("id") Long id,
            @Param("paymentKey") String paymentKey,
            @Param("approvedAt") LocalDateTime approvedAt,
            @Param("from") Collection<PaymentOrderStatus> from);

    /** 승인되지 않은 것을 확인해 닫는다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            "update PaymentOrder o set o.status = com.ssafy.kkugi.domain.payment.model.PaymentOrderStatus.FAILED,"
                    + " o.failureCode = :failureCode, o.nextCheckAt = null"
                    + " where o.id = :id and o.status in :from")
    int markFailed(
            @Param("id") Long id,
            @Param("failureCode") String failureCode,
            @Param("from") Collection<PaymentOrderStatus> from);

    /** 결과를 모르는 채로 두고 다음 확인 시각을 정한다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            "update PaymentOrder o set o.status = com.ssafy.kkugi.domain.payment.model.PaymentOrderStatus.UNKNOWN,"
                    + " o.failureCode = :reason, o.nextCheckAt = :nextCheckAt"
                    + " where o.id = :id and o.status in :from")
    int markUnknown(
            @Param("id") Long id,
            @Param("reason") String reason,
            @Param("nextCheckAt") LocalDateTime nextCheckAt,
            @Param("from") Collection<PaymentOrderStatus> from);
}

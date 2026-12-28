package com.ssafy.kkugi.domain.payment.application;

import com.ssafy.kkugi.domain.payment.application.PaymentGateway.Provider;
import com.ssafy.kkugi.domain.payment.model.PaymentOrder;
import com.ssafy.kkugi.domain.payment.model.PaymentOrderRepository;
import com.ssafy.kkugi.domain.payment.model.PaymentOrderStatus;
import com.ssafy.kkugi.domain.payment.model.PaymentProduct;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/** 상품 조회와 주문 만들기(ADR-0038). 금액은 서버의 상품 정의에서만 정한다. */
@Service
public class PaymentOrderService {
    private final PaymentOrderRepository orders;
    private final PaymentGateway gateway;
    private final PaymentClock clock;
    private final TransactionTemplate writeTx;
    private final TransactionTemplate readTx;

    public PaymentOrderService(
            PaymentOrderRepository orders,
            PaymentGateway gateway,
            PaymentClock clock,
            PlatformTransactionManager transactionManager) {
        this.orders = orders;
        this.gateway = gateway;
        this.clock = clock;
        this.writeTx = new TransactionTemplate(transactionManager);
        this.readTx = new TransactionTemplate(transactionManager);
        this.readTx.setReadOnly(true);
    }

    /** 파는 상품과 결제창을 여는 데 필요한 값. 결과를 확인 중인 결제가 있으면 함께 알려 두 번 사지 않게 한다. */
    public Catalog catalog(Long memberId) {
        return new Catalog(
                gateway.provider(),
                gateway.clientKey(),
                Arrays.stream(PaymentProduct.values())
                        .map(p -> new Product(p, p.getDisplayName(), p.getAmount()))
                        .toList(),
                readTx.execute(
                        status ->
                                orders.existsByMemberIdAndStatusIn(
                                        memberId, PaymentOrderStatus.UNRESOLVED)));
    }

    /**
     * 주문을 만든다. 같은 회원의 같은 {@code clientRequestId}면 처음 만든 주문을 돌려준다.
     *
     * <p>유일 키에 걸린 트랜잭션은 되돌려야 하므로 트랜잭션을 직접 열고, 다시 찾기는 새 트랜잭션에서 한다.
     *
     * @throws BusinessException 결제를 끈 서버면 {@code PAYMENT_UNAVAILABLE}(503), 같은 키로 다른 상품을 주문하면
     *     {@code PAYMENT_ORDER_CONFLICT}(409)
     */
    public PaymentOrderView create(Long memberId, UUID clientRequestId, PaymentProduct product) {
        if (gateway.provider() == Provider.OFF) {
            throw new BusinessException(ErrorCode.PAYMENT_UNAVAILABLE);
        }
        PaymentOrder order;
        try {
            order =
                    writeTx.execute(
                            status ->
                                    orders.findByMemberIdAndClientRequestId(
                                                    memberId, clientRequestId.toString())
                                            .orElseGet(
                                                    () ->
                                                            orders.saveAndFlush(
                                                                    PaymentOrder.create(
                                                                            memberId,
                                                                            clientRequestId,
                                                                            product,
                                                                            clock.now()))));
        } catch (DataIntegrityViolationException e) {
            order =
                    readTx.execute(
                            status ->
                                    orders.findByMemberIdAndClientRequestId(
                                                    memberId, clientRequestId.toString())
                                            .orElseThrow(() -> e));
        }
        if (order.getProduct() != product) {
            throw new BusinessException(ErrorCode.PAYMENT_ORDER_CONFLICT);
        }
        return PaymentOrderView.of(order);
    }

    /**
     * 내 주문을 본다. 다른 회원의 주문은 없는 주문과 같다.
     *
     * @throws BusinessException {@code PAYMENT_ORDER_NOT_FOUND}(404)
     */
    @Transactional(readOnly = true)
    public PaymentOrderView get(Long memberId, String orderNo) {
        return orders.findByOrderNoAndMemberId(orderNo, memberId)
                .map(PaymentOrderView::of)
                .orElseThrow(() -> new BusinessException(ErrorCode.PAYMENT_ORDER_NOT_FOUND));
    }

    /**
     * @param clientKey 결제창이 없는 결제사면 null
     * @param checkingPayment 이 회원에게 승인 결과를 확인 중인 주문이 있다
     */
    public record Catalog(
            Provider provider, String clientKey, List<Product> products, boolean checkingPayment) {}

    public record Product(PaymentProduct code, String name, long amount) {}
}

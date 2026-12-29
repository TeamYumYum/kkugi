package com.ssafy.kkugi.infrastructure.payment;

import com.ssafy.kkugi.domain.payment.application.PaymentGateway;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 로컬 개발용 가짜 결제사(ADR-0038). 키 없이 결제 흐름을 볼 수 있게 모든 결제를 승인한다. 결제 키가 {@code fail}로 끝나면 거절한다. 기록은 메모리에만
 * 있어 서버를 다시 켜면 사라진다.
 */
class FakePaymentGateway implements PaymentGateway {
    private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
    private final Map<String, Payment> payments = new ConcurrentHashMap<>();

    @Override
    public Provider provider() {
        return Provider.FAKE;
    }

    @Override
    public String clientKey() {
        return null;
    }

    @Override
    public ConfirmResult confirm(ConfirmCommand command) {
        if (command.paymentKey().endsWith("fail")) {
            return new ConfirmResult.Rejected("REJECT_CARD_COMPANY");
        }
        return new ConfirmResult.Approved(
                payments.computeIfAbsent(
                        command.paymentKey(),
                        key ->
                                new Payment(
                                        key,
                                        command.orderNo(),
                                        command.amount(),
                                        PaymentState.DONE,
                                        "fake-" + UUID.randomUUID(),
                                        LocalDateTime.now(ZONE))));
    }

    @Override
    public LookupResult find(String paymentKey) {
        Payment payment = payments.get(paymentKey);
        return payment == null ? new LookupResult.NotFound() : new LookupResult.Found(payment);
    }

    @Override
    public TransactionsResult transactions(LocalDateTime from, LocalDateTime to) {
        // 서버를 다시 켜면 기록이 사라져 정상 결제가 결제사 누락으로 보인다. 그래서 대사를 하지 않는다
        return new TransactionsResult.Unavailable("FAKE_PROVIDER");
    }
}

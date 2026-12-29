package com.ssafy.kkugi.infrastructure.payment;

import com.ssafy.kkugi.domain.payment.application.PaymentGateway;
import java.time.LocalDateTime;

/** 결제를 끈 서버의 결제사. 서비스가 먼저 막으므로 불리지 않는다. 불려도 아무것도 승인하지 않는다. */
class DisabledPaymentGateway implements PaymentGateway {
    private static final String REASON = "PAYMENT_OFF";

    @Override
    public Provider provider() {
        return Provider.OFF;
    }

    @Override
    public String clientKey() {
        return null;
    }

    @Override
    public ConfirmResult confirm(ConfirmCommand command) {
        return new ConfirmResult.Unknown(REASON);
    }

    @Override
    public LookupResult find(String paymentKey) {
        return new LookupResult.Unavailable(REASON);
    }

    @Override
    public TransactionsResult transactions(LocalDateTime from, LocalDateTime to) {
        return new TransactionsResult.Unavailable(REASON);
    }
}

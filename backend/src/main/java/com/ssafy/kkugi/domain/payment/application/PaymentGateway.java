package com.ssafy.kkugi.domain.payment.application;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 결제사 포트(ADR-0038). 구현은 {@code infrastructure/payment}에 있다. 예외를 던지지 않고 결과로 알린다. 호출은 최대 1분까지 걸릴 수
 * 있으므로 트랜잭션 안에서 부르지 않는다.
 */
public interface PaymentGateway {

    /** 이 서버가 쓰는 결제사. */
    Provider provider();

    /** 브라우저가 결제창을 여는 공개 키. 결제창이 없는 결제사면 null이다. */
    String clientKey();

    /** 승인을 요청한다. 같은 {@code idempotencyKey}로 여러 번 불러도 결제사는 한 번만 승인한다. */
    ConfirmResult confirm(ConfirmCommand command);

    /** 결제 키로 결제의 지금 상태를 읽는다. */
    LookupResult find(String paymentKey);

    /** 기간 안의 거래를 모두 읽는다. 승인과 취소가 따로 나온다. 한 쪽이라도 못 읽으면 전체가 실패다. */
    TransactionsResult transactions(LocalDateTime from, LocalDateTime to);

    /** 결제사 종류. */
    enum Provider {
        /** 결제를 받지 않는다. */
        OFF,
        /** 로컬 개발용 가짜 결제사. 돈도 외부 호출도 없다. */
        FAKE,
        /** 토스페이먼츠 테스트 상점. */
        TOSS
    }

    record ConfirmCommand(String paymentKey, String orderNo, long amount, String idempotencyKey) {}

    /** 승인 요청의 결과. */
    sealed interface ConfirmResult {
        /** 결제사가 승인했다. */
        record Approved(Payment payment) implements ConfirmResult {}

        /** 승인되지 않은 것이 확실하다. 카드사 거절처럼 결제사가 거절 코드를 준 경우만이다. */
        record Rejected(String code) implements ConfirmResult {}

        /** 승인됐는지 모른다. 시간 초과, 연결 끊김, 5xx, 처리 중, 모르는 오류다. */
        record Unknown(String reason) implements ConfirmResult {}
    }

    /** 결제 조회의 결과. */
    sealed interface LookupResult {
        record Found(Payment payment) implements LookupResult {}

        /** 결제사에 그 결제가 없다. */
        record NotFound() implements LookupResult {}

        /** 조회하지 못했다. */
        record Unavailable(String reason) implements LookupResult {}
    }

    /** 거래 조회의 결과. */
    sealed interface TransactionsResult {
        record Fetched(List<Transaction> transactions) implements TransactionsResult {}

        record Unavailable(String reason) implements TransactionsResult {}
    }

    /**
     * 결제사가 말한 결제의 지금 상태.
     *
     * @param transactionKey 마지막 거래 키. 승인 상태면 승인 거래의 키다
     * @param approvedAt 승인 시각(한국 시간). 승인 전이면 null이다
     */
    record Payment(
            String paymentKey,
            String orderNo,
            long amount,
            PaymentState state,
            String transactionKey,
            LocalDateTime approvedAt) {}

    /** 거래 한 건. */
    record Transaction(
            String transactionKey,
            String paymentKey,
            String orderNo,
            long amount,
            PaymentState state,
            LocalDateTime transactedAt) {}

    /** 결제사 상태를 우리가 구분하는 만큼만 나눈 값. */
    enum PaymentState {
        /** 승인 전이다. 아직 승인할 수 있다. */
        PENDING,
        /** 승인됐다. */
        DONE,
        /** 승인되지 않고 끝났다. */
        NOT_APPROVED,
        /** 승인된 뒤 전액 취소됐다. */
        CANCELED,
        /** 승인된 뒤 일부만 취소됐다. */
        PARTIAL_CANCELED,
        /** 모르는 상태다. */
        OTHER
    }
}

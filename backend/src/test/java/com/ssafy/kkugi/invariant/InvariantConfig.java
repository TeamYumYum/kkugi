package com.ssafy.kkugi.invariant;

import com.ssafy.kkugi.domain.coaching.application.AdjustOutcome;
import com.ssafy.kkugi.domain.coaching.application.LastMealNotifier;
import com.ssafy.kkugi.domain.coaching.application.PlanAdjuster;
import com.ssafy.kkugi.domain.coaching.application.WeeklyReportNotifier;
import com.ssafy.kkugi.domain.coaching.model.AdjustmentBasis;
import com.ssafy.kkugi.domain.coaching.model.EstimateState;
import com.ssafy.kkugi.domain.payment.application.PaymentClock;
import com.ssafy.kkugi.domain.payment.application.PaymentGateway;
import com.ssafy.kkugi.domain.payment.application.PaymentWebhookVerifier;
import com.ssafy.kkugi.domain.workout.application.AiRoutineRecommender;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** 서버 밖에 있는 것(결제사, 계산 서버, AI)과 시계의 대역. 부르기 전과 후에 순서를 바꿀 수 있게 멈춘다. */
@TestConfiguration
@Import({GatedDataSourceConfig.class, com.ssafy.kkugi.global.event.EventPump.class})
class InvariantConfig {

    @Bean
    @Primary
    Clock2 invariantPaymentClock() {
        return new Clock2();
    }

    @Bean
    @Primary
    Gateway invariantGateway(Clock2 clock) {
        return new Gateway(clock);
    }

    @Bean
    @Primary
    PaymentWebhookVerifier invariantWebhookVerifier() {
        return (body, signature, time) ->
                Optional.of(new PaymentWebhookVerifier.Notice(new String(body)));
    }

    @Bean
    @Primary
    PlanAdjuster invariantAdjuster() {
        return request -> {
            Interleaver.gate("계산 서버 호출");
            BigDecimal target = new BigDecimal("1650.0");
            AdjustOutcome outcome =
                    new AdjustOutcome.Adjusted(
                            target,
                            new EstimateState(2100.0, 70_000.0),
                            new AdjustmentBasis(
                                    2000, 12, 7, -0.14, 2100.0, target, null, false, null));
            Interleaver.gate("계산 서버 응답");
            return outcome;
        };
    }

    @Bean
    @Primary
    Recommender invariantRecommender() {
        return new Recommender();
    }

    @Bean
    @Primary
    Notices invariantNotices() {
        return new Notices();
    }

    /** 커밋된 뒤에 나가는 푸시를 센다. */
    static final class Notices implements LastMealNotifier, WeeklyReportNotifier {
        private final Map<String, Integer> sent = new ConcurrentHashMap<>();

        void reset() {
            sent.clear();
        }

        Map<String, Integer> sent() {
            return Map.copyOf(sent);
        }

        private void count(String key) {
            TransactionSynchronizationManager.registerSynchronization(
                    new TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            sent.merge(key, 1, Integer::sum);
                        }
                    });
        }

        @Override
        public void notifyRecommendation(Long memberId, LocalDate date, String foodName) {
            count("C17 " + memberId + " " + date);
        }

        @Override
        public void notifyArrival(Long memberId, LocalDate weekStartDate) {
            count("C15 " + memberId + " " + weekStartDate);
        }
    }

    static final class Clock2 extends PaymentClock {
        private volatile Duration offset = Duration.ZERO;

        @Override
        public LocalDateTime now() {
            return super.now().plus(offset);
        }

        void advance(Duration by) {
            offset = offset.plus(by);
        }

        void reset() {
            offset = Duration.ZERO;
        }
    }

    static final class Recommender implements AiRoutineRecommender {
        volatile boolean down;

        @Override
        public Optional<Recommendation> recommend(Request request) {
            Interleaver.gate("AI 호출");
            boolean failed = down;
            Interleaver.gate("AI 응답");
            if (failed) {
                throw new IllegalStateException("AI 장애");
            }
            Candidate first =
                    request.candidates().stream()
                            .filter(c -> c.recordType().name().equals("REPS"))
                            .findFirst()
                            .orElseThrow();
            return Optional.of(
                    new Recommendation(
                            List.of(
                                    new RecommendedRoutine(
                                            "추천",
                                            3,
                                            List.of(
                                                    new RecommendedExercise(
                                                            first.exerciseId(), 3, 10, null, 60)))),
                            "설명",
                            false,
                            "test-model"));
        }
    }

    /** 결제사. 같은 멱등키의 승인은 한 번만 처리한다. */
    static final class Gateway implements PaymentGateway {
        enum Fault {
            NONE,
            /** 승인했지만 응답이 오지 않았다. */
            APPROVED_BUT_LOST,
            /** 요청이 닿지 않았다. */
            NOT_REACHED,
            REJECTED
        }

        private final Clock2 clock;
        private final Map<String, Payment> approved = new HashMap<>();
        private final List<Transaction> transactions = new ArrayList<>();
        volatile Fault fault = Fault.NONE;

        Gateway(Clock2 clock) {
            this.clock = clock;
        }

        synchronized void reset() {
            approved.clear();
            transactions.clear();
            fault = Fault.NONE;
        }

        synchronized Map<String, Payment> approved() {
            return Map.copyOf(approved);
        }

        /** 결제사에만 승인 기록이 있는 상태를 만든다. */
        synchronized void approve(String key, String orderNo, long amount) {
            if (approved.containsKey(key)) {
                return;
            }
            LocalDateTime now = clock.now();
            approved.put(
                    key, new Payment(key, orderNo, amount, PaymentState.DONE, "tx-" + key, now));
            transactions.add(
                    new Transaction("tx-" + key, key, orderNo, amount, PaymentState.DONE, now));
        }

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
            Interleaver.gate("결제사 승인 요청");
            Fault now = fault;
            if (now == Fault.NONE || now == Fault.APPROVED_BUT_LOST) {
                approve(command.paymentKey(), command.orderNo(), command.amount());
            }
            Interleaver.gate("결제사 승인 응답");
            return switch (now) {
                case NONE -> new ConfirmResult.Approved(approved().get(command.paymentKey()));
                case REJECTED -> new ConfirmResult.Rejected("REJECT_CARD_PAYMENT");
                default -> new ConfirmResult.Unknown("TIMEOUT");
            };
        }

        @Override
        public LookupResult find(String paymentKey) {
            Interleaver.gate("결제사 조회 요청");
            Payment payment = approved().get(paymentKey);
            Interleaver.gate("결제사 조회 응답");
            return payment == null ? new LookupResult.NotFound() : new LookupResult.Found(payment);
        }

        @Override
        public TransactionsResult transactions(LocalDateTime from, LocalDateTime to) {
            Interleaver.gate("결제사 거래 조회 요청");
            List<Transaction> found;
            synchronized (this) {
                found = List.copyOf(transactions);
            }
            Interleaver.gate("결제사 거래 조회 응답");
            return new TransactionsResult.Fetched(found);
        }
    }
}

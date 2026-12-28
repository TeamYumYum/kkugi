package com.ssafy.kkugi.domain.payment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 고장을 일부러 내는 토스페이먼츠 대역(ADR-0038). 실제 HTTP로 답하므로 {@code TossPaymentGateway}의 시간 제한과 오류 분류까지 함께 시험한다.
 * 응답 모양과 오류 코드는 토스 공개 문서를 따른다.
 *
 * <p>돈의 정답은 이 대역이 가진다. {@link #approvals}는 실제로 승인한 거래이고, 테스트는 이것과 내부 원장을 비교한다. 같은 멱등키는 처음 답을 다시 주고,
 * 이미 승인한 결제 키는 다시 승인하지 않는다.
 */
public class FakeTossServer implements AutoCloseable {

    /** 승인 요청 하나에 내는 고장. */
    public enum Fault {
        /** 정상으로 승인한다. */
        NONE,
        /** 승인한 뒤 답하지 않고 연결을 끊는다. */
        APPROVE_THEN_DROP,
        /** 승인한 뒤 클라이언트의 시간 제한보다 늦게 답한다. */
        APPROVE_THEN_STALL,
        /** 클라이언트가 시간 제한으로 포기한 뒤에야 승인한다. */
        APPROVE_LATE,
        /** 승인한 뒤 500으로 답한다. */
        APPROVE_THEN_500,
        /** 승인하지 않고 연결을 끊는다. */
        DROP,
        /** 승인하지 않고 500으로 답한다. */
        ERROR_500,
        /** 카드사가 거절한다. */
        REJECT
    }

    private static final String AUTHORIZATION = "Basic dGVzdF9za191bml0Og==";
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private final HttpServer server;
    private final Map<String, Payment> payments = new ConcurrentHashMap<>();
    private final Map<String, Reply> idempotent = new ConcurrentHashMap<>();
    private final ConcurrentLinkedQueue<Transaction> transactions = new ConcurrentLinkedQueue<>();
    private final AtomicInteger confirmRequests = new AtomicInteger();
    private volatile Function<String, Fault> faults = orderId -> Fault.NONE;
    private volatile Consumer<String> afterApproval = orderId -> {};
    private volatile Consumer<String> beforeApproval = orderId -> {};
    private volatile long latencyMillis;
    private volatile long stallMillis = 3_000;
    private volatile boolean lookupDown;
    private volatile double followUpDropRate;
    private volatile Runnable beforeLookup = () -> {};

    public FakeTossServer() {
        try {
            server =
                    HttpServer.create(
                            new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 256);
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.createContext("/v1/payments/confirm", exchange -> handle(exchange, this::confirm));
        server.createContext("/v1/payments/", exchange -> handle(exchange, this::lookup));
        server.createContext("/v1/transactions", exchange -> handle(exchange, this::list));
        server.start();
    }

    public String baseUrl() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    public void reset() {
        payments.clear();
        idempotent.clear();
        transactions.clear();
        confirmRequests.set(0);
        faults = orderId -> Fault.NONE;
        afterApproval = orderId -> {};
        beforeApproval = orderId -> {};
        latencyMillis = 0;
        lookupDown = false;
        followUpDropRate = 0;
        beforeLookup = () -> {};
    }

    /** 주문번호마다 낼 고장을 정한다. 승인 요청이 올 때마다 부른다. */
    public void faults(Function<String, Fault> value) {
        faults = value;
    }

    /** 승인 처리에 걸리는 시간. */
    public void latency(long millis) {
        latencyMillis = millis;
    }

    public void stall(long millis) {
        stallMillis = millis;
    }

    public void lookupDown(boolean value) {
        lookupDown = value;
    }

    /** 조회와 취소 요청이 처리되지 않고 끊기는 비율. */
    public void followUpDropRate(double value) {
        followUpDropRate = value;
    }

    /** 결제 조회를 받고 답하기 전에 부른다. */
    public void beforeLookup(Runnable hook) {
        beforeLookup = hook;
    }

    /** 승인 요청을 받고 승인하기 전에 부른다. */
    public void beforeApproval(Consumer<String> hook) {
        beforeApproval = hook;
    }

    /** 승인한 직후, 답하기 전에 부른다. */
    public void afterApproval(Consumer<String> hook) {
        afterApproval = hook;
    }

    /** 회원이 결제창에서 인증을 마친 결제를 만든다. */
    public String authorize(String orderId, long amount) {
        String key = "tgen_" + UUID.randomUUID();
        payments.put(key, new Payment(key, orderId, amount));
        return key;
    }

    /** 결제 상태를 억지로 바꾼다. */
    public void state(String paymentKey, String status) {
        Payment payment = payments.get(paymentKey);
        synchronized (payment) {
            payment.status = status;
        }
    }

    /** 서비스를 거치지 않고 결제사에서만 승인된 거래를 만든다. */
    public String approveOutside(String orderId, long amount) {
        String key = authorize(orderId, amount);
        Payment payment = payments.get(key);
        synchronized (payment) {
            approve(payment);
        }
        return key;
    }

    /** 결제사 화면에서 전액 취소한 것처럼 만든다. */
    public void cancelOutside(String paymentKey) {
        Payment payment = payments.get(paymentKey);
        synchronized (payment) {
            payment.status = "CANCELED";
            payment.transactionKey = UUID.randomUUID().toString();
            transactions.add(
                    new Transaction(
                            payment.transactionKey,
                            payment.key,
                            payment.orderId,
                            payment.amount,
                            "CANCELED",
                            nowSeconds()));
        }
    }

    /** 결제사 거래 목록에서 뺀다. */
    public void forget(String orderId) {
        transactions.removeIf(t -> t.orderId.equals(orderId));
    }

    /** 결제사 거래 금액을 바꾼다. */
    public void changeAmount(String orderId, long amount) {
        List<Transaction> matched =
                transactions.stream().filter(t -> t.orderId.equals(orderId)).toList();
        transactions.removeAll(matched);
        matched.forEach(
                t ->
                        transactions.add(
                                new Transaction(
                                        t.key, t.paymentKey, t.orderId, amount, t.status, t.at)));
    }

    /** 실제로 승인한 거래의 주문번호. 같은 주문이 두 번 나오면 돈을 두 번 받은 것이다. */
    public List<String> approvals() {
        return transactions.stream()
                .filter(t -> t.status.equals("DONE"))
                .map(Transaction::orderId)
                .toList();
    }

    /** 승인했고 취소하지 않은 거래의 주문번호. 지금 결제사가 쥔 돈이다. */
    public List<String> heldApprovals() {
        Set<String> canceled =
                transactions.stream()
                        .filter(t -> t.status.equals("CANCELED"))
                        .map(Transaction::paymentKey)
                        .collect(Collectors.toSet());
        return transactions.stream()
                .filter(t -> t.status.equals("DONE") && !canceled.contains(t.paymentKey))
                .map(Transaction::orderId)
                .toList();
    }

    public int confirmRequests() {
        return confirmRequests.get();
    }

    private void confirm(HttpExchange exchange, Map<String, String> query) throws IOException {
        JsonNode body = JSON.readTree(exchange.getRequestBody().readAllBytes());
        confirmRequests.incrementAndGet();
        String idempotencyKey = exchange.getRequestHeaders().getFirst("Idempotency-Key");
        String orderId = body.path("orderId").asText();
        beforeApproval.accept(orderId);
        sleep(latencyMillis);
        Fault fault = faults.apply(orderId);
        if (fault == Fault.DROP) {
            exchange.close();
            return;
        }
        if (fault == Fault.APPROVE_LATE) {
            sleep(stallMillis);
        }
        if (fault == Fault.ERROR_500) {
            send(exchange, error(500, "FAILED_INTERNAL_SYSTEM_PROCESSING"));
            return;
        }
        Reply reply =
                idempotencyKey == null
                        ? decide(body, fault)
                        : idempotent.computeIfAbsent(idempotencyKey, key -> decide(body, fault));
        afterApproval.accept(orderId);
        switch (fault) {
            case APPROVE_THEN_DROP, APPROVE_LATE -> exchange.close();
            case APPROVE_THEN_500 ->
                    send(exchange, error(500, "FAILED_PAYMENT_INTERNAL_SYSTEM_PROCESSING"));
            case APPROVE_THEN_STALL -> {
                sleep(stallMillis);
                send(exchange, reply);
            }
            default -> send(exchange, reply);
        }
    }

    private Reply decide(JsonNode body, Fault fault) {
        Payment payment = payments.get(body.path("paymentKey").asText());
        if (payment == null) {
            return error(404, "NOT_FOUND_PAYMENT");
        }
        synchronized (payment) {
            if (!payment.orderId.equals(body.path("orderId").asText())
                    || payment.amount != body.path("amount").asLong()) {
                return error(400, "INVALID_REQUEST");
            }
            if (payment.status.equals("DONE")) {
                return error(400, "ALREADY_PROCESSED_PAYMENT");
            }
            if (!payment.status.equals("IN_PROGRESS")) {
                return error(404, "NOT_FOUND_PAYMENT_SESSION");
            }
            if (fault == Fault.REJECT) {
                payment.status = "ABORTED";
                return error(403, "REJECT_CARD_COMPANY");
            }
            approve(payment);
            return new Reply(200, payment.toMap());
        }
    }

    private void approve(Payment payment) {
        payment.status = "DONE";
        payment.approvedAt = nowSeconds();
        payment.transactionKey = UUID.randomUUID().toString();
        transactions.add(
                new Transaction(
                        payment.transactionKey,
                        payment.key,
                        payment.orderId,
                        payment.amount,
                        "DONE",
                        payment.approvedAt));
    }

    private void lookup(HttpExchange exchange, Map<String, String> query) throws IOException {
        if (lookupDown) {
            send(exchange, error(500, "FAILED_INTERNAL_SYSTEM_PROCESSING"));
            return;
        }
        beforeLookup.run();
        if (ThreadLocalRandom.current().nextDouble() < followUpDropRate) {
            return;
        }
        String[] path = exchange.getRequestURI().getPath().split("/");
        Payment payment = payments.get(path[3]);
        if (payment == null) {
            send(exchange, error(404, "NOT_FOUND_PAYMENT"));
            return;
        }
        synchronized (payment) {
            if (path.length > 4 && path[4].equals("cancel")) {
                if (!payment.status.equals("DONE")) {
                    send(exchange, error(403, "NOT_CANCELABLE_PAYMENT"));
                    return;
                }
                cancelOutside(payment.key);
            }
            send(exchange, new Reply(200, payment.toMap()));
        }
    }

    private void list(HttpExchange exchange, Map<String, String> query) throws IOException {
        OffsetDateTime from = parse(query.get("startDate"));
        OffsetDateTime to = parse(query.get("endDate"));
        int limit = Integer.parseInt(query.get("limit"));
        List<Transaction> sorted =
                transactions.stream()
                        .filter(t -> !t.at.isBefore(from) && !t.at.isAfter(to))
                        .sorted(Comparator.comparing(Transaction::at).thenComparing(t -> t.key))
                        .toList();
        String after = query.get("startingAfter");
        List<Object> page = new ArrayList<>();
        boolean started = after == null;
        for (Transaction transaction : sorted) {
            if (started && page.size() < limit) {
                page.add(transaction.toMap());
            }
            started = started || transaction.key.equals(after);
        }
        send(exchange, new Reply(200, page));
    }

    private static OffsetDateTime parse(String local) {
        return java.time.LocalDateTime.parse(local).atZone(SEOUL).toOffsetDateTime();
    }

    private static OffsetDateTime nowSeconds() {
        return OffsetDateTime.now(SEOUL).truncatedTo(ChronoUnit.SECONDS);
    }

    private static Reply error(int status, String code) {
        return new Reply(status, Map.of("code", code, "message", "고장 주입"));
    }

    private static void handle(HttpExchange exchange, Handler handler) throws IOException {
        Map<String, String> query = new LinkedHashMap<>();
        String raw = exchange.getRequestURI().getRawQuery();
        if (raw != null) {
            for (String pair : raw.split("&")) {
                String[] parts = pair.split("=", 2);
                query.put(parts[0], URLDecoder.decode(parts[1], StandardCharsets.UTF_8));
            }
        }
        try (exchange) {
            // 시크릿 키 원문 test_sk_unit 뒤에 콜론을 붙여 base64로 바꾼 값이다. 서버가 헤더를 잘못 만들면 실제 결제사처럼 거절한다
            if (!AUTHORIZATION.equals(exchange.getRequestHeaders().getFirst("Authorization"))) {
                send(exchange, error(401, "UNAUTHORIZED_KEY"));
                return;
            }
            handler.handle(exchange, query);
        }
    }

    private static void send(HttpExchange exchange, Reply reply) throws IOException {
        byte[] bytes = JSON.writeValueAsBytes(reply.body);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(reply.status, bytes.length);
        exchange.getResponseBody().write(bytes);
    }

    private static void sleep(long millis) {
        if (millis <= 0) {
            return;
        }
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void close() {
        server.stop(0);
    }

    private interface Handler {
        void handle(HttpExchange exchange, Map<String, String> query) throws IOException;
    }

    private record Reply(int status, Object body) {}

    private record Transaction(
            String key,
            String paymentKey,
            String orderId,
            long amount,
            String status,
            OffsetDateTime at) {
        Map<String, Object> toMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("transactionKey", key);
            map.put("paymentKey", paymentKey);
            map.put("orderId", orderId);
            map.put("amount", amount);
            map.put("status", status);
            map.put("transactionAt", at.toString().replace("Z", "+00:00"));
            return map;
        }
    }

    private static final class Payment {
        private final String key;
        private final String orderId;
        private final long amount;
        private String status = "IN_PROGRESS";
        private String transactionKey;
        private OffsetDateTime approvedAt;

        private Payment(String key, String orderId, long amount) {
            this.key = key;
            this.orderId = orderId;
            this.amount = amount;
        }

        private Map<String, Object> toMap() {
            Map<String, Object> map = new LinkedHashMap<>();
            map.put("paymentKey", key);
            map.put("orderId", orderId);
            map.put("totalAmount", amount);
            map.put("status", status);
            map.put("lastTransactionKey", transactionKey);
            map.put("approvedAt", approvedAt == null ? null : approvedAt.toString());
            return map;
        }
    }
}

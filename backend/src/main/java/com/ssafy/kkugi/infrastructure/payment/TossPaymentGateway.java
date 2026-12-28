package com.ssafy.kkugi.infrastructure.payment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ssafy.kkugi.domain.payment.application.PaymentGateway;
import com.ssafy.kkugi.global.properties.PaymentProperties;
import java.io.IOException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * 토스페이먼츠 결제 API(ADR-0038). 승인, 결제 조회, 거래 조회만 쓴다. 취소는 부르지 않는다.
 *
 * <p>승인의 실패는 좁게 본다. {@link #REJECTED}에 든 코드만 "승인되지 않은 것이 확실하다"로 돌려준다. 시간 초과, 5xx, 429, 처리 중 409, 키
 * 오류, 이미 처리한 결제, 모르는 코드는 모두 "모른다"다. 모른다고 한 주문은 복구 작업이 조회로 정하므로 틀려도 늦어질 뿐이다. 거절로 잘못 보면 돈만 나간 주문이
 * 생긴다.
 */
class TossPaymentGateway implements PaymentGateway {
    private static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final int PAGE_SIZE = 1_000;

    /** 거래 조회의 쪽 수 상한. 넘으면 일부만 보고 판단하지 않도록 실패로 끝낸다. */
    private static final int MAX_PAGES = 100;

    /** 카드사나 은행이 거절해 승인되지 않은 것이 확실한 코드. */
    static final Set<String> REJECTED =
            Set.of(
                    "REJECT_CARD_COMPANY",
                    "REJECT_ACCOUNT_PAYMENT",
                    "INVALID_REJECT_CARD",
                    "INVALID_STOPPED_CARD",
                    "INVALID_CARD_LOST_OR_STOLEN",
                    "INVALID_CARD_EXPIRATION",
                    "NOT_SUPPORTED_CARD_TYPE",
                    "BELOW_MINIMUM_AMOUNT",
                    "EXCEED_MAX_AMOUNT",
                    "EXCEED_MAX_PAYMENT_AMOUNT",
                    "EXCEED_MAX_DAILY_PAYMENT_COUNT",
                    "EXCEED_MAX_ONE_DAY_WITHDRAW_AMOUNT",
                    "EXCEED_MAX_ONE_TIME_WITHDRAW_AMOUNT");

    private final String clientKey;
    private final RestClient confirmClient;
    private final RestClient lookupClient;
    private final RestClient transactionsClient;

    TossPaymentGateway(PaymentProperties.Toss properties) {
        this.clientKey = properties.clientKey();
        this.confirmClient = client(properties, properties.confirmReadTimeout());
        this.lookupClient = client(properties, properties.lookupReadTimeout());
        this.transactionsClient = client(properties, properties.transactionsReadTimeout());
    }

    private static RestClient client(PaymentProperties.Toss properties, Duration readTimeout) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(properties.connectTimeout());
        factory.setReadTimeout(readTimeout);
        return RestClient.builder()
                .baseUrl(properties.baseUrl())
                .requestFactory(factory)
                // 시크릿 키가 사용자 이름이고 비밀번호는 비운다
                .defaultHeaders(headers -> headers.setBasicAuth(properties.secretKey(), ""))
                .build();
    }

    @Override
    public Provider provider() {
        return Provider.TOSS;
    }

    @Override
    public String clientKey() {
        return clientKey;
    }

    @Override
    public ConfirmResult confirm(ConfirmCommand command) {
        Reply reply;
        try {
            reply =
                    send(
                            confirmClient
                                    .post()
                                    .uri("/v1/payments/confirm")
                                    .header("Idempotency-Key", command.idempotencyKey())
                                    .contentType(MediaType.APPLICATION_JSON)
                                    .body(
                                            Map.of(
                                                    "paymentKey", command.paymentKey(),
                                                    "orderId", command.orderNo(),
                                                    "amount", command.amount())));
        } catch (RuntimeException e) {
            return new ConfirmResult.Unknown(reason(e));
        }
        if (reply.isSuccess()) {
            try {
                Payment payment = payment(reply.body());
                return payment.state() == PaymentState.DONE
                        ? new ConfirmResult.Approved(payment)
                        : new ConfirmResult.Unknown("STATE_" + payment.state());
            } catch (RuntimeException e) {
                return new ConfirmResult.Unknown("INVALID_RESPONSE");
            }
        }
        String code = reply.errorCode();
        return reply.status() < 500 && REJECTED.contains(code)
                ? new ConfirmResult.Rejected(code)
                : new ConfirmResult.Unknown(code);
    }

    @Override
    public LookupResult find(String paymentKey) {
        try {
            Reply reply = send(lookupClient.get().uri("/v1/payments/{paymentKey}", paymentKey));
            if (reply.isSuccess()) {
                return new LookupResult.Found(payment(reply.body()));
            }
            return reply.status() == 404 && "NOT_FOUND_PAYMENT".equals(reply.errorCode())
                    ? new LookupResult.NotFound()
                    : new LookupResult.Unavailable(reply.errorCode());
        } catch (RuntimeException e) {
            return new LookupResult.Unavailable(reason(e));
        }
    }

    @Override
    public TransactionsResult transactions(LocalDateTime from, LocalDateTime to) {
        List<Transaction> all = new ArrayList<>();
        String startingAfter = null;
        try {
            for (int page = 0; page < MAX_PAGES; page++) {
                String cursor = startingAfter;
                Reply reply =
                        send(
                                transactionsClient
                                        .get()
                                        .uri(
                                                uri -> {
                                                    uri.path("/v1/transactions")
                                                            .queryParam("startDate", seconds(from))
                                                            .queryParam("endDate", seconds(to))
                                                            .queryParam("limit", PAGE_SIZE);
                                                    if (cursor != null) {
                                                        uri.queryParam("startingAfter", cursor);
                                                    }
                                                    return uri.build();
                                                }));
                if (!reply.isSuccess()) {
                    return new TransactionsResult.Unavailable(reply.errorCode());
                }
                if (!reply.body().isArray()) {
                    return new TransactionsResult.Unavailable("INVALID_RESPONSE");
                }
                for (JsonNode node : reply.body()) {
                    all.add(transaction(node));
                }
                if (reply.body().size() < PAGE_SIZE) {
                    return new TransactionsResult.Fetched(List.copyOf(all));
                }
                startingAfter = all.getLast().transactionKey();
            }
        } catch (RuntimeException e) {
            return new TransactionsResult.Unavailable(reason(e));
        }
        return new TransactionsResult.Unavailable("TOO_MANY_TRANSACTIONS");
    }

    /** 상태 코드와 관계없이 본문을 읽는다. 연결 실패와 시간 초과는 예외로 나온다. */
    private static Reply send(RestClient.RequestHeadersSpec<?> request) {
        return request.header(HttpHeaders.ACCEPT, MediaType.APPLICATION_JSON_VALUE)
                .exchange(
                        (req, response) -> {
                            byte[] bytes = response.getBody().readAllBytes();
                            JsonNode body;
                            try {
                                body = JSON.readTree(bytes);
                            } catch (IOException e) {
                                body = JSON.createObjectNode();
                            }
                            return new Reply(response.getStatusCode().value(), body);
                        });
    }

    private static Payment payment(JsonNode node) {
        return new Payment(
                required(node, "paymentKey"),
                required(node, "orderId"),
                amount(node, "totalAmount"),
                state(node),
                text(node, "lastTransactionKey"),
                time(text(node, "approvedAt")));
    }

    private static Transaction transaction(JsonNode node) {
        return new Transaction(
                required(node, "transactionKey"),
                required(node, "paymentKey"),
                required(node, "orderId"),
                amount(node, "amount"),
                state(node),
                time(required(node, "transactionAt")));
    }

    private static PaymentState state(JsonNode node) {
        return switch (required(node, "status")) {
            case "READY", "IN_PROGRESS" -> PaymentState.PENDING;
            case "DONE" -> PaymentState.DONE;
            case "ABORTED", "EXPIRED" -> PaymentState.NOT_APPROVED;
            case "CANCELED" -> PaymentState.CANCELED;
            case "PARTIAL_CANCELED" -> PaymentState.PARTIAL_CANCELED;
            default -> PaymentState.OTHER;
        };
    }

    private static long amount(JsonNode node, String field) {
        JsonNode value = node.path(field);
        if (!value.isNumber() || value.decimalValue().stripTrailingZeros().scale() > 0) {
            throw new IllegalArgumentException("금액이 정수가 아니다: " + field);
        }
        return value.longValue();
    }

    private static String required(JsonNode node, String field) {
        String value = text(node, field);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("응답에 값이 없다: " + field);
        }
        return value;
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isTextual() ? value.asText() : null;
    }

    private static LocalDateTime time(String value) {
        return value == null
                ? null
                : OffsetDateTime.parse(value).atZoneSameInstant(ZONE).toLocalDateTime();
    }

    private static String seconds(LocalDateTime time) {
        return time.truncatedTo(ChronoUnit.SECONDS).format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
    }

    /** 예외의 종류만 남긴다. 메시지에는 요청 주소가 들어 있을 수 있다. */
    private static String reason(RuntimeException e) {
        Throwable cause = e.getCause() == null ? e : e.getCause();
        return cause.getClass().getSimpleName();
    }

    private record Reply(int status, JsonNode body) {
        boolean isSuccess() {
            return status >= 200 && status < 300;
        }

        String errorCode() {
            String code = text(body, "code");
            return code == null || code.length() > 80 ? "HTTP_" + status : code;
        }
    }
}

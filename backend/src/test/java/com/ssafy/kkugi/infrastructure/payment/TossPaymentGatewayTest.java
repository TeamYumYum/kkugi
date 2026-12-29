package com.ssafy.kkugi.infrastructure.payment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import com.ssafy.kkugi.domain.payment.FakeTossServer;
import com.ssafy.kkugi.domain.payment.application.PaymentGateway;
import com.ssafy.kkugi.domain.payment.application.PaymentGateway.ConfirmCommand;
import com.ssafy.kkugi.domain.payment.application.PaymentGateway.ConfirmResult;
import com.ssafy.kkugi.domain.payment.application.PaymentGateway.LookupResult;
import java.io.IOException;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** 서버가 만드는 인증 헤더를 확인한다. 대역은 정해진 헤더가 아니면 401로 답한다(ADR-0038). */
class TossPaymentGatewayTest {

    @Test
    void 시크릿_키_원문을_받아_콜론을_붙이고_인코딩해_보낸다() {
        assertThat(confirmWith("test_sk_unit")).isInstanceOf(ConfirmResult.Approved.class);
    }

    @Test
    void 키가_틀리면_결제_실패로_단정하지_않는다() {
        assertThat(confirmWith("test_sk_wrong")).isInstanceOf(ConfirmResult.Unknown.class);
    }

    @Test
    void 결제사에_연결되지_않으면_연결_제한_시간_안에_포기한다() throws Exception {
        List<Socket> waiting = new ArrayList<>();
        try (ServerSocket full = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            assumeTrue(fillBacklog(full, waiting), "이 운영체제에서는 연결을 기다리게 만들 수 없다");
            Lookup lookup =
                    assertTimeoutPreemptively(
                            Duration.ofSeconds(10),
                            () ->
                                    lookupWith(
                                            "http://127.0.0.1:" + full.getLocalPort(),
                                            Duration.ofMillis(300)));

            assertThat(lookup.result()).isInstanceOf(LookupResult.Unavailable.class);
            // 기본값 3초가 아니라 설정한 값을 쓴다
            assertThat(lookup.took()).isLessThan(Duration.ofSeconds(2));
        } finally {
            for (Socket socket : waiting) {
                socket.close();
            }
        }
    }

    /** 연결을 받지 않는 서버의 대기열을 채운다. 다음 연결은 리눅스에서 거절도 응답도 받지 못하고 기다린다. */
    private static boolean fillBacklog(ServerSocket server, List<Socket> waiting)
            throws IOException {
        for (int i = 0; i < 10; i++) {
            Socket socket = new Socket();
            waiting.add(socket);
            try {
                socket.connect(server.getLocalSocketAddress(), 200);
            } catch (SocketTimeoutException e) {
                return true;
            } catch (ConnectException e) {
                return false;
            }
        }
        return false;
    }

    private record Lookup(LookupResult result, Duration took) {}

    private static Lookup lookupWith(String baseUrl, Duration connectTimeout) {
        Lookup[] lookup = new Lookup[1];
        new ApplicationContextRunner()
                .withUserConfiguration(PaymentGatewayConfig.class)
                .withPropertyValues(
                        "kkugi.payment.mode=TOSS",
                        "kkugi.payment.toss.base-url=" + baseUrl,
                        "kkugi.payment.toss.client-key=test_ck_unit",
                        "kkugi.payment.toss.secret-key=test_sk_unit",
                        "kkugi.payment.toss.connect-timeout=" + connectTimeout.toMillis() + "ms")
                .run(
                        context -> {
                            PaymentGateway gateway = context.getBean(PaymentGateway.class);
                            long start = System.nanoTime();
                            LookupResult result = gateway.find("payment-key");
                            lookup[0] =
                                    new Lookup(result, Duration.ofNanos(System.nanoTime() - start));
                        });
        return lookup[0];
    }

    private static ConfirmResult confirmWith(String secretKey) {
        try (FakeTossServer toss = new FakeTossServer()) {
            String paymentKey = toss.authorize("KK-1", 3_900);
            ConfirmResult[] result = new ConfirmResult[1];
            new ApplicationContextRunner()
                    .withUserConfiguration(PaymentGatewayConfig.class)
                    .withPropertyValues(
                            "kkugi.payment.mode=TOSS",
                            "kkugi.payment.toss.base-url=" + toss.baseUrl(),
                            "kkugi.payment.toss.client-key=test_ck_unit",
                            "kkugi.payment.toss.secret-key=" + secretKey)
                    .run(
                            context ->
                                    result[0] =
                                            context.getBean(PaymentGateway.class)
                                                    .confirm(
                                                            new ConfirmCommand(
                                                                    paymentKey,
                                                                    "KK-1",
                                                                    3_900,
                                                                    "confirm-KK-1")));
            return result[0];
        }
    }
}

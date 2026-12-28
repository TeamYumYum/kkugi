package com.ssafy.kkugi.infrastructure.redis;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.meal.application.PhotoRecognitionClaims.Claim;
import com.ssafy.kkugi.domain.meal.application.PhotoRecognitionClaims.Outcome;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;

/**
 * Redis에 닿지 못할 때 요청을 오래 붙잡지 않고 실행권 없이 진행하는지 본다. 실제 Redis는 {@link RedisPhotoRecognitionClaimsIT}가
 * 쓴다.
 */
class RedisPhotoRecognitionClaimsTest {

    private static final Duration LIMIT = Duration.ofMillis(200);

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

    @Test
    void 연결이_거부되면_실행권_없이_진행한다() throws Exception {
        int port;
        try (ServerSocket socket = new ServerSocket(0)) {
            port = socket.getLocalPort();
        }
        assertBypassed(port);
    }

    @Test
    void Redis가_응답하지_않는_채_서버가_떠도_요청은_연결을_기다리지_않는다() throws Exception {
        try (ServerSocket silent = new ServerSocket(0, 50, InetAddress.getLoopbackAddress())) {
            assertBypassed(silent.getLocalPort());
        }
    }

    private void assertBypassed(int port) {
        RedisPhotoRecognitionClaims claims =
                new RedisPhotoRecognitionClaims(
                        new LettuceConnectionFactory("127.0.0.1", port), registry);
        claims.start();
        try {
            long start = System.nanoTime();
            try (Claim claim = claims.acquire(UUID.randomUUID())) {
                assertThat(claim.outcome()).isEqualTo(Outcome.BYPASSED);
            }
            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(LIMIT);
            assertThat(
                            registry.counter(
                                            RedisPhotoRecognitionClaims.METRIC,
                                            "outcome",
                                            "bypassed")
                                    .count())
                    .isEqualTo(1);
        } finally {
            claims.destroy();
        }
    }
}

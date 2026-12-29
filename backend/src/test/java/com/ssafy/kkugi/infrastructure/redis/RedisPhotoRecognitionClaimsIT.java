package com.ssafy.kkugi.infrastructure.redis;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.meal.application.PhotoRecognitionClaims.Claim;
import com.ssafy.kkugi.domain.meal.application.PhotoRecognitionClaims.Outcome;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * 사진 인식 실행권의 배타, 연장, 만료, 소유자 확인을 운영과 같은 Redis 7.4에서 본다. {@code claims}와 {@code other}는 서로 다른 서버를
 * 대신한다.
 *
 * <p>Docker가 필요하므로 기본 빌드에서 빼고 {@code ./gradlew mysqlTest}로 돌린다.
 */
@Tag("mysql")
@Testcontainers
class RedisPhotoRecognitionClaimsIT {

    private static final Duration LEASE = Duration.ofMillis(600);

    @Container
    static final GenericContainer<?> REDIS =
            new GenericContainer<>("redis:7.4-alpine").withExposedPorts(6379);

    private final UUID clientUuid = UUID.randomUUID();
    private final String key = RedisPhotoRecognitionClaims.KEY_PREFIX + clientUuid;
    private LettuceConnectionFactory shared;
    private StringRedisTemplate redis;
    private RedisPhotoRecognitionClaims claims;
    private RedisPhotoRecognitionClaims other;

    @BeforeEach
    void connect() {
        shared = new LettuceConnectionFactory(REDIS.getHost(), REDIS.getMappedPort(6379));
        shared.afterPropertiesSet();
        shared.start();
        redis = new StringRedisTemplate(shared);
        claims = claims(Duration.ofSeconds(10));
        other = claims(Duration.ofSeconds(10));
    }

    @AfterEach
    void disconnect() {
        claims.destroy();
        other.destroy();
        shared.destroy();
    }

    @Test
    void 두_서버에_동시에_와도_한_번에_하나만_실행권을_가진다() throws Exception {
        AtomicInteger holding = new AtomicInteger();
        AtomicInteger maxHolding = new AtomicInteger();
        List<Callable<Outcome>> requests = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            RedisPhotoRecognitionClaims server = i % 2 == 0 ? claims : other;
            requests.add(
                    () -> {
                        try (Claim claim = server.acquire(clientUuid)) {
                            maxHolding.accumulateAndGet(holding.incrementAndGet(), Math::max);
                            Thread.sleep(50);
                            holding.decrementAndGet();
                            return claim.outcome();
                        }
                    });
        }
        List<Outcome> outcomes = new ArrayList<>();
        try (ExecutorService executor = Executors.newFixedThreadPool(10)) {
            for (Future<Outcome> result : executor.invokeAll(requests)) {
                outcomes.add(result.get());
            }
        }

        assertThat(maxHolding).hasValue(1);
        assertThat(outcomes).doesNotContain(Outcome.BYPASSED).contains(Outcome.WAITED);
        assertThat(redis.hasKey(key)).isFalse();
    }

    @Test
    void 만료보다_오래_걸려도_살아_있는_소유자의_실행권은_연장된다() throws Exception {
        try (Claim claim = claims.acquire(clientUuid)) {
            String owner = redis.opsForValue().get(key);
            Thread.sleep(LEASE.multipliedBy(3).toMillis());
            assertThat(redis.opsForValue().get(key)).isNotNull().isEqualTo(owner);
        }
        assertThat(redis.hasKey(key)).isFalse();
    }

    @Test
    void 닫은_실행권은_더_연장하지_않는다() throws Exception {
        claims.acquire(clientUuid).close();
        long closed = scriptCalls();

        Thread.sleep(LEASE.multipliedBy(2).toMillis());

        assertThat(scriptCalls()).isEqualTo(closed);
    }

    @Test
    void 소유자가_사라지면_만료_뒤_다음_요청이_잡는다() {
        // 연장하지 않는 소유자다. 처리 중에 죽은 서버가 남긴 키와 같다
        redis.opsForValue().set(key, "dead-server", LEASE);

        try (Claim claim = claims.acquire(clientUuid)) {
            assertThat(claim.outcome()).isEqualTo(Outcome.WAITED);
        }
    }

    @Test
    void 늦게_끝난_요청은_다음_소유자의_실행권을_연장하거나_지우지_않는다() throws Exception {
        Claim late = claims.acquire(clientUuid);
        redis.opsForValue().set(key, "next-owner", Duration.ofSeconds(30));

        Thread.sleep(LEASE.toMillis());
        late.close();

        assertThat(redis.opsForValue().get(key)).isEqualTo("next-owner");
        assertThat(redis.getExpire(key)).isGreaterThan(20);
    }

    @Test
    void 기다림이_제한_시간을_넘으면_실행권_없이_진행한다() {
        redis.opsForValue().set(key, "stuck", Duration.ofSeconds(30));
        RedisPhotoRecognitionClaims impatient = claims(Duration.ofMillis(300));
        try (Claim claim = impatient.acquire(clientUuid)) {
            assertThat(claim.outcome()).isEqualTo(Outcome.BYPASSED);
        } finally {
            impatient.destroy();
        }
        assertThat(redis.opsForValue().get(key)).isEqualTo("stuck");
    }

    @Test
    void 쓰던_Redis가_멈추면_짧게_기다리고_실행권_없이_진행하며_되살아나면_다시_잡는다() throws Exception {
        claims.acquire(clientUuid).close();
        long start;
        pause();
        try {
            start = System.nanoTime();
            try (Claim claim = claims.acquire(clientUuid)) {
                assertThat(claim.outcome()).isEqualTo(Outcome.BYPASSED);
            }
            assertThat(Duration.ofNanos(System.nanoTime() - start))
                    .isLessThan(Duration.ofSeconds(1));
        } finally {
            unpause();
        }
        assertAcquiresWithin(claims, Duration.ofSeconds(10));
    }

    @Test
    void Redis가_멈춘_채_서버가_떠도_되살아나면_실행권을_잡는다() throws Exception {
        RedisPhotoRecognitionClaims booted;
        pause();
        try {
            booted = claims(Duration.ofSeconds(10));
            assertThat(booted.acquire(clientUuid).outcome()).isEqualTo(Outcome.BYPASSED);
        } finally {
            unpause();
        }
        try {
            assertAcquiresWithin(booted, Duration.ofSeconds(10));
        } finally {
            booted.destroy();
        }
    }

    @Test
    void 응답만_늦고_Redis에서는_잡힌_실행권을_남기지_않는다() throws Exception {
        RedisPhotoRecognitionClaims longLease =
                claims(Duration.ofSeconds(30), Duration.ofSeconds(10));
        try {
            pause();
            try {
                assertThat(longLease.acquire(clientUuid).outcome()).isEqualTo(Outcome.BYPASSED);
                Thread.sleep(100);
            } finally {
                unpause();
            }
            Thread.sleep(1000);
            assertThat(redis.hasKey(key)).isFalse();
        } finally {
            longLease.destroy();
        }
    }

    @Test
    void 연장이_한_번_실패해도_다음_주기에_다시_연장한다() throws Exception {
        RedisPhotoRecognitionClaims server = claims(Duration.ofSeconds(3), Duration.ofSeconds(10));
        try (Claim claim = server.acquire(clientUuid)) {
            String owner = redis.opsForValue().get(key);
            Thread.sleep(800);
            pause();
            Thread.sleep(700);
            unpause();
            Thread.sleep(4000);
            assertThat(redis.opsForValue().get(key)).isNotNull().isEqualTo(owner);
        } finally {
            server.destroy();
        }
    }

    @Test
    void 쓰던_Redis의_연결이_끊기면_제한_시간을_기다리지_않고_진행한다() throws Exception {
        try (GenericContainer<?> stopped =
                new GenericContainer<>("redis:7.4-alpine").withExposedPorts(6379)) {
            stopped.start();
            LettuceConnectionFactory factory =
                    new LettuceConnectionFactory(stopped.getHost(), stopped.getMappedPort(6379));
            RedisPhotoRecognitionClaims server =
                    new RedisPhotoRecognitionClaims(
                            factory, new SimpleMeterRegistry(), LEASE, Duration.ofSeconds(10));
            server.start();
            try {
                try (Claim claim = server.acquire(clientUuid)) {
                    assertThat(claim.outcome()).isEqualTo(Outcome.ACQUIRED);
                }
                stopped.stop();
                Thread.sleep(500);

                long start = System.nanoTime();
                assertThat(server.acquire(clientUuid).outcome()).isEqualTo(Outcome.BYPASSED);
                assertThat(Duration.ofNanos(System.nanoTime() - start))
                        .isLessThan(Duration.ofMillis(200));
            } finally {
                server.destroy();
            }
        }
    }

    /** Redis가 지금까지 실행한 스크립트 수. 연장과 해제가 스크립트를 쓴다. */
    private long scriptCalls() {
        Properties stats =
                redis.execute(
                        (RedisCallback<Properties>)
                                connection -> connection.serverCommands().info("commandstats"));
        return Stream.of("cmdstat_eval", "cmdstat_evalsha")
                .map(command -> stats.getProperty(command, "calls=0,"))
                .mapToLong(stat -> Long.parseLong(stat.split("[=,]")[1]))
                .sum();
    }

    private static void assertAcquiresWithin(RedisPhotoRecognitionClaims server, Duration limit)
            throws InterruptedException {
        long deadline = System.nanoTime() + limit.toNanos();
        Outcome outcome;
        do {
            try (Claim claim = server.acquire(UUID.randomUUID())) {
                outcome = claim.outcome();
            }
            Thread.sleep(100);
        } while (outcome == Outcome.BYPASSED && System.nanoTime() < deadline);
        assertThat(outcome).isEqualTo(Outcome.ACQUIRED);
    }

    private static void pause() {
        REDIS.getDockerClient().pauseContainerCmd(REDIS.getContainerId()).exec();
    }

    private static void unpause() {
        REDIS.getDockerClient().unpauseContainerCmd(REDIS.getContainerId()).exec();
    }

    private RedisPhotoRecognitionClaims claims(Duration maxWait) {
        return claims(LEASE, maxWait);
    }

    private RedisPhotoRecognitionClaims claims(Duration lease, Duration maxWait) {
        RedisPhotoRecognitionClaims created =
                new RedisPhotoRecognitionClaims(shared, new SimpleMeterRegistry(), lease, maxWait);
        created.start();
        return created;
    }
}

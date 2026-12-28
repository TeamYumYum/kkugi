package com.ssafy.kkugi.infrastructure.redis;

import com.ssafy.kkugi.domain.meal.application.PhotoRecognitionClaims;
import io.lettuce.core.ClientOptions;
import io.lettuce.core.SocketOptions;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.SmartLifecycle;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.stereotype.Component;

/**
 * Redis {@code SET NX PX}로 잡는 사진 인식 실행권. 키는 {@code meal:photo-recognition:claim:{clientUuid}}, 값은
 * 요청마다 만든 소유자 값이다.
 *
 * <p>만료({@link #LEASE})를 짧게 두고 살아 있는 소유자가 연장한다. 서버가 처리 중에 죽으면 연장이 멈춰, 다시 보낸 요청이 만료 시간만 기다리고 이어받는다.
 * 해제와 연장은 소유자 값이 맞을 때만 한다.
 *
 * <p>Redis에 닿지 못하면 실행권 없이 진행하게 한다. 이때 요청이 Redis를 오래 기다리지 않도록 전용 연결에 짧은 제한 시간을 둔다. 공용 연결의 제한 시간은
 * 리프레시 토큰 저장소도 쓰므로 바꾸지 않는다.
 */
@Slf4j
@Component
public class RedisPhotoRecognitionClaims
        implements PhotoRecognitionClaims, SmartLifecycle, DisposableBean {

    static final String KEY_PREFIX = "meal:photo-recognition:claim:";
    static final String METRIC = "kkugi.meal.photo-recognition.claims";

    /** 서버가 죽었을 때 다시 보낸 요청이 기다리는 시간의 상한이다. */
    static final Duration LEASE = Duration.ofSeconds(5);

    /**
     * 넘기면 실행권 없이 처음부터 인식한다. 인식 서버 대기(최대 12초)를 더해도 폰의 읽기 제한(30초) 안에 들어야 한다. 앞 요청은 저장소가 느리지 않으면 이 안에
     * 끝난다.
     */
    static final Duration MAX_WAIT = Duration.ofSeconds(15);

    /** 앱 서버에서 데이터 서버 Redis까지의 왕복(약 2.7ms)보다 충분히 길다. */
    static final Duration REDIS_TIMEOUT = Duration.ofMillis(300);

    private static final Duration CONNECT_INTERVAL = Duration.ofSeconds(1);
    private static final Duration RETRY_INTERVAL = Duration.ofMillis(100);

    private static final RedisScript<Long> RELEASE =
            new DefaultRedisScript<>(
                    "if redis.call('GET', KEYS[1]) == ARGV[1] then"
                            + " return redis.call('DEL', KEYS[1]) end return 0",
                    Long.class);
    private static final RedisScript<Long> EXTEND =
            new DefaultRedisScript<>(
                    "if redis.call('GET', KEYS[1]) == ARGV[1] then"
                            + " return redis.call('PEXPIRE', KEYS[1], ARGV[2]) end return 0",
                    Long.class);

    private final LettuceConnectionFactory connectionFactory;
    private final StringRedisTemplate redis;
    private final MeterRegistry registry;
    private final Duration lease;
    private final Duration maxWait;
    private volatile boolean connected;
    private volatile boolean running;
    private final ScheduledExecutorService background =
            Executors.newSingleThreadScheduledExecutor(
                    Thread.ofPlatform().daemon().name("photo-claim").factory());

    @Autowired
    public RedisPhotoRecognitionClaims(LettuceConnectionFactory shared, MeterRegistry registry) {
        this(shared, registry, LEASE, MAX_WAIT);
    }

    /** 테스트가 짧은 시간을 넣는다. */
    RedisPhotoRecognitionClaims(
            LettuceConnectionFactory shared,
            MeterRegistry registry,
            Duration lease,
            Duration maxWait) {
        this.connectionFactory = dedicated(shared);
        this.redis = new StringRedisTemplate(connectionFactory);
        this.registry = registry;
        this.lease = lease;
        this.maxWait = maxWait;
    }

    /** 이미지 빌드의 연습 실행은 여기까지 오지 않는다. 그래서 Redis 없이도 연습 실행이 끝난다(backend/README.md). */
    @Override
    public void start() {
        running = true;
        connect(true);
    }

    @Override
    public void stop() {
        // 처리 중인 요청이 실행권을 놓을 수 있게 연결은 destroy에서 닫는다
        running = false;
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    private void connect(boolean first) {
        try (RedisConnection connection = connectionFactory.getConnection()) {
            connection.ping();
            connected = true;
            log.info("사진 인식 실행권의 Redis 연결을 맺었다.");
        } catch (DataAccessException e) {
            if (first) {
                log.warn(
                        "Redis에 연결하지 못해 사진 인식 실행권 없이 동작한다. 연결될 때까지 다시 시도한다. cause={}",
                        e.getClass().getSimpleName());
            }
            background.schedule(
                    () -> connect(false), CONNECT_INTERVAL.toMillis(), TimeUnit.MILLISECONDS);
        }
    }

    /** 주소, 비밀번호, DB 번호만 물려받는다. 공용 연결에 TLS를 켜면 여기에도 켜야 한다. */
    private static LettuceConnectionFactory dedicated(LettuceConnectionFactory shared) {
        LettuceConnectionFactory factory =
                new LettuceConnectionFactory(
                        shared.getStandaloneConfiguration(),
                        LettuceClientConfiguration.builder()
                                .commandTimeout(REDIS_TIMEOUT)
                                .shutdownTimeout(Duration.ZERO)
                                .clientOptions(
                                        ClientOptions.builder()
                                                // 끊긴 동안 명령을 쌓아 두고 제한 시간까지 기다리지 않는다
                                                .disconnectedBehavior(
                                                        ClientOptions.DisconnectedBehavior
                                                                .REJECT_COMMANDS)
                                                .socketOptions(
                                                        SocketOptions.builder()
                                                                .connectTimeout(REDIS_TIMEOUT)
                                                                .build())
                                                .build())
                                .build());
        factory.afterPropertiesSet();
        factory.start();
        return factory;
    }

    @Override
    public Claim acquire(UUID clientUuid) {
        if (!connected) {
            return bypassed();
        }
        String key = KEY_PREFIX + clientUuid;
        String owner = UUID.randomUUID().toString();
        long deadline = System.nanoTime() + maxWait.toNanos();
        Outcome outcome = Outcome.ACQUIRED;
        try {
            while (!Boolean.TRUE.equals(redis.opsForValue().setIfAbsent(key, owner, lease))) {
                if (System.nanoTime() >= deadline) {
                    log.warn("사진 인식 실행권을 기다리다 제한 시간을 넘겨 실행권 없이 진행한다. clientUuid={}", clientUuid);
                    return bypassed();
                }
                outcome = Outcome.WAITED;
                Thread.sleep(RETRY_INTERVAL);
            }
        } catch (DataAccessException e) {
            log.warn("Redis에 닿지 못해 사진 인식 실행권 없이 진행한다. cause={}", e.getClass().getSimpleName());
            // 응답만 늦고 Redis에서는 잡혔을 수 있다. 그대로 두면 다음 요청이 주인 없는 실행권의 만료를 기다린다.
            // 같은 연결의 명령은 차례로 처리되므로 이 해제는 늦은 SET 뒤에 적용된다
            background.execute(() -> release(key, owner));
            return bypassed();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return bypassed();
        }
        count(outcome);
        return new RedisClaim(key, owner, outcome);
    }

    private Claim bypassed() {
        count(Outcome.BYPASSED);
        return new Bypassed();
    }

    private void release(String key, String owner) {
        try {
            redis.execute(RELEASE, List.of(key), owner);
        } catch (DataAccessException e) {
            log.warn("사진 인식 실행권을 놓지 못해 만료를 기다린다. cause={}", e.getClass().getSimpleName());
        }
    }

    private void count(Outcome outcome) {
        registry.counter(METRIC, "outcome", outcome.name().toLowerCase()).increment();
    }

    @Override
    public void destroy() {
        background.shutdownNow();
        connectionFactory.destroy();
    }

    private record Bypassed() implements Claim {
        @Override
        public Outcome outcome() {
            return Outcome.BYPASSED;
        }

        @Override
        public void close() {
            // 잡은 것이 없다
        }
    }

    private final class RedisClaim implements Claim {

        private final String key;
        private final String owner;
        private final Outcome outcome;
        private final ScheduledFuture<?> extension;
        private volatile boolean closed;

        private RedisClaim(String key, String owner, Outcome outcome) {
            this.key = key;
            this.owner = owner;
            this.outcome = outcome;
            long period = lease.toMillis() / 3;
            this.extension =
                    background.scheduleAtFixedRate(
                            this::extend, period, period, TimeUnit.MILLISECONDS);
        }

        @Override
        public Outcome outcome() {
            return outcome;
        }

        private void extend() {
            try {
                Long extended =
                        redis.execute(
                                EXTEND, List.of(key), owner, String.valueOf(lease.toMillis()));
                if (!closed && (extended == null || extended == 0)) {
                    log.warn("사진 인식 실행권을 처리 중에 잃었다. key={}", key);
                    // 예외로 끝내 반복을 멈춘다. 잃은 실행권은 되찾지 않는다
                    throw new ClaimLostException();
                }
            } catch (DataAccessException e) {
                log.warn("사진 인식 실행권을 연장하지 못했다. cause={}", e.getClass().getSimpleName());
            }
        }

        @Override
        public void close() {
            closed = true;
            extension.cancel(false);
            release(key, owner);
        }
    }

    private static final class ClaimLostException extends RuntimeException {}
}

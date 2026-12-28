package com.ssafy.kkugi.global.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.coaching.application.StartWeightService;
import com.ssafy.kkugi.domain.growth.application.GrowthService;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingService;
import com.ssafy.kkugi.domain.member.application.MemberRegistrar;
import com.ssafy.kkugi.domain.member.application.ProfileCommand;
import com.ssafy.kkugi.domain.member.application.SocialIdentity;
import com.ssafy.kkugi.domain.member.model.ActivityLevel;
import com.ssafy.kkugi.domain.member.model.Gender;
import com.ssafy.kkugi.domain.member.model.HealthGoal;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.apache.kafka.clients.admin.Admin;
import org.apache.kafka.clients.admin.AdminClientConfig;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.kafka.core.DefaultKafkaProducerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.mysql.MySQLContainer;

/**
 * ADR-0039 T9~T15, T18. Kafka를 켠 서버에서 온보딩이 세 핸들러에 닿는 경로를 실제 브로커와 MySQL로 본다. 릴레이의 정기 실행은 꺼져 있어 직접
 * 부른다.
 *
 * <p>Docker가 필요하므로 {@code ./gradlew mysqlTest}로 돌린다.
 */
@Tag("mysql")
@Testcontainers
@DirtiesContext
@SpringBootTest(
        properties = {
            "spring.flyway.enabled=true",
            "spring.jpa.hibernate.ddl-auto=none",
            KafkaEventConfig.ENABLED_PROPERTY + "=true"
        })
class OnboardingKafkaMysqlIT {

    private static final String TOPIC = "kkugi.member-onboarded";
    private static final String TOPIC_ROW = "kafka." + TOPIC;
    private static final String WEIGHT = "coaching.record-start-weight-on-member-onboarded";

    @Container @ServiceConnection
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");

    @Container static final KafkaContainer KAFKA = new KafkaContainer("apache/kafka:4.1.1");

    @DynamicPropertySource
    static void kafka(DynamicPropertyRegistry registry) {
        registry.add("kkugi.event.kafka.bootstrap-servers", KAFKA::getBootstrapServers);
    }

    @Autowired private MemberRegistrar memberRegistrar;
    @Autowired private MemberOnboardingService onboarding;
    @Autowired private EventPublicationRelay relay;
    @Autowired private KafkaOutboxPublisher kafkaOutboxPublisher;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ThreadPoolTaskExecutor eventExecutor;
    @Autowired private ThreadPoolTaskExecutor eventRecoveryExecutor;
    @Autowired private DefaultKafkaProducerFactory<String, String> producers;
    @MockitoSpyBean private StartWeightService startWeight;
    @MockitoSpyBean private GrowthService growth;

    private long member;

    @BeforeEach
    void register() {
        jdbc.update("delete from event_publication");
        member = registerMember();
    }

    private long registerMember() {
        String id = "kafka-" + UUID.randomUUID();
        return memberRegistrar
                .register(new SocialIdentity(SocialProvider.EMAIL_DEV, id, id))
                .getId();
    }

    // T9
    @Test
    void 발행_기록은_토픽_앞으로_한_줄이고_세_핸들러가_모두_처리한다() {
        onboard();

        awaitHandled(1, 1, 1);
        assertThat(handlerIds()).containsExactly(TOPIC_ROW);
        await().untilAsserted(() -> assertThat(unprocessed()).isZero());
    }

    // T10. 처리한 뒤 offset을 커밋하기 전에 꺼지거나, 브로커의 확인만 잃어 같은 이벤트가 두 번 들어간 경우다
    @Test
    void 같은_이벤트가_토픽에_두_번_들어가도_결과는_한_번이다() {
        onboard();
        awaitHandled(1, 1, 1);

        LocalDate onboardedOn =
                jdbc.queryForObject(
                        "select recorded_on from weight_record where member_id = ?",
                        LocalDate.class,
                        member);
        sendRaw("{\"memberId\":" + member + ",\"onboardedOn\":\"" + onboardedOn + "\"}");

        await().atMost(Duration.ofSeconds(20))
                .untilAsserted(
                        () -> {
                            verify(startWeight, times(2)).recordStartWeight(eq(member), any());
                            verify(growth, times(2)).start(eq(member), any());
                        });
        assertThat(handled()).containsExactly(1, 1, 1);
    }

    // T11
    @Test
    void 거듭_실패한_핸들러만_발행_기록으로_옮겨지고_릴레이가_마무리한다() {
        doThrow(new IllegalStateException("테스트가 일부러 낸 실패"))
                .doThrow(new IllegalStateException("테스트가 일부러 낸 실패"))
                .doThrow(new IllegalStateException("테스트가 일부러 낸 실패"))
                .doCallRealMethod()
                .when(startWeight)
                .recordStartWeight(eq(member), any());

        onboard();

        awaitHandled(1, 1, 0);
        await().atMost(Duration.ofSeconds(20))
                .untilAsserted(
                        () ->
                                assertThat(handlerIds())
                                        .containsExactlyInAnyOrder(TOPIC_ROW, WEIGHT));
        relayDue();
        awaitHandled(1, 1, 1);
    }

    // T12. 읽을 수 없는 메시지가 파티션을 막지 않는다
    @Test
    void 읽을_수_없는_메시지는_옮겨두고_다음_이벤트를_처리한다() {
        for (String broken : List.of("not-json", "{\"memberId\":1} trailing", "")) {
            sendRaw(broken);
        }
        onboard();

        awaitHandled(1, 1, 1);
        // 핸들러 셋이 세 건씩 옮겼다
        await().atMost(Duration.ofSeconds(20))
                .untilAsserted(
                        () ->
                                assertThat(
                                                handlerIds().stream()
                                                        .filter(id -> !id.equals(TOPIC_ROW))
                                                        .count())
                                        .isEqualTo(9));
    }

    // T13. 요청 스레드와 이벤트 실행기는 브로커를 기다리지 않는다
    @Test
    void 브로커가_멈춰도_온보딩은_끝나고_돌아오면_저절로_전달한다() {
        // 토픽과 소비자가 준비된 상태에서 멈춘다
        onboard();
        awaitHandled(1, 1, 1);
        register();

        KAFKA.getDockerClient().pauseContainerCmd(KAFKA.getContainerId()).exec();
        try {
            Instant began = Instant.now();
            onboard();
            assertThat(Duration.between(began, Instant.now())).isLessThan(Duration.ofSeconds(2));
            assertThat(eventExecutor.getThreadPoolExecutor().getActiveCount()).isZero();

            // 전송이 한 번 이상 실패할 시간을 준다. 릴레이는 토픽 앞의 줄을 건드리지 않는다
            await().pollDelay(Duration.ofSeconds(8))
                    .atMost(Duration.ofSeconds(12))
                    .until(() -> true);
            assertThat(relay.relay()).isZero();
            assertThat(handled()).containsExactly(0, 0, 0);
            assertThat(unprocessed()).isEqualTo(1);
            assertThat(attempts()).isEqualTo(1);
        } finally {
            KAFKA.getDockerClient().unpauseContainerCmd(KAFKA.getContainerId()).exec();
        }

        awaitHandled(1, 1, 1);
        await().untilAsserted(() -> assertThat(unprocessed()).isZero());
    }

    // T14. 한 회차 상한을 넘는 줄도 모두 보내고, 두 서버가 함께 보내도 같은 줄을 나눠 갖는다
    @Test
    void 두_서버가_함께_보내도_한_줄은_한_번만_차지한다() throws Exception {
        // 이미 처리한 이벤트를 쓴다. 처리할 수 없는 이벤트를 쓰면 재시도가 토픽에 밀려 다른 테스트를 막는다
        onboard();
        awaitHandled(1, 1, 1);
        await().untilAsserted(() -> assertThat(unprocessed()).isZero());
        String payload = jdbc.queryForObject("select payload from event_publication", String.class);
        kafkaOutboxPublisher.stop();
        try {
            int rows = KafkaOutboxPublisher.BATCH_SIZE + 100;
            LocalDateTime now = LocalDateTime.of(2026, 1, 1, 0, 0);
            jdbc.batchUpdate(
                    "insert into event_publication"
                            + " (event_type, handler_id, payload, attempts, next_attempt_at)"
                            + " values ('t', ?, ?, 1, ?)",
                    IntStream.range(0, rows)
                            .mapToObj(i -> new Object[] {TOPIC_ROW, payload, now})
                            .toList());

            try (ExecutorService servers = Executors.newFixedThreadPool(2)) {
                Future<Integer> one = servers.submit(this::publishAll);
                Future<Integer> two = servers.submit(this::publishAll);
                assertThat(one.get(30, TimeUnit.SECONDS) + two.get(30, TimeUnit.SECONDS))
                        .isEqualTo(rows);
            }
            assertThat(unprocessed()).isZero();
        } finally {
            kafkaOutboxPublisher.start();
        }
    }

    // T15. 읽을 수 없는 발행 기록은 브로커 장애로 오인해 되풀이하지 않고 멈춘다. 같은 회차의 다른 줄은 보낸다
    @Test
    void 읽을_수_없는_발행_기록은_멈추고_나머지는_보낸다() {
        jdbc.update(
                "insert into event_publication"
                        + " (event_type, handler_id, payload, attempts, next_attempt_at)"
                        + " values ('t', ?, '[]', 1, ?)",
                TOPIC_ROW,
                LocalDateTime.of(2026, 1, 1, 0, 0));
        onboard();

        awaitHandled(1, 1, 1);
        await().untilAsserted(() -> assertThat(unprocessed()).isEqualTo(1));
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from event_publication"
                                        + " where processed_at is null and next_attempt_at is null",
                                Integer.class))
                .isEqualTo(1);
    }

    // T18. 브로커가 디스크를 잃어 토픽이 사라진 경우다. 서버를 다시 켜지 않아도 새 이벤트가 전달되고, Runbook의 SQL로 지난 이벤트를 다시 보낸다
    @Test
    void 토픽이_사라지면_다시_만들어_보내고_처리한_기록도_되돌려_보낼_수_있다() throws Exception {
        onboard();
        awaitHandled(1, 1, 1);
        await().untilAsserted(() -> assertThat(unprocessed()).isZero());
        long before = member;
        try (Admin admin =
                Admin.create(
                        Map.of(
                                AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG,
                                KAFKA.getBootstrapServers()))) {
            admin.deleteTopics(List.of(TOPIC)).all().get(10, TimeUnit.SECONDS);
        }
        jdbc.update("delete from weight_record where member_id = ?", before);
        jdbc.update(
                "update event_publication"
                        + " set processed_at = null, attempts = 1, next_attempt_at = created_at"
                        + " where handler_id = ? and processed_at >= '2026-01-01 00:00:00'",
                TOPIC_ROW);
        member = registerMember();
        onboard();

        awaitHandled(1, 1, 1);
        member = before;
        awaitHandled(1, 1, 1);
        await().atMost(Duration.ofSeconds(20))
                .untilAsserted(() -> assertThat(unprocessed()).isZero());
    }

    /** 남은 줄이 없을 때까지 보낸다. 다른 서버가 잠근 줄은 건너뛰므로 한 회차가 비어도 줄이 남았을 수 있다. */
    private int publishAll() throws Exception {
        int claimed = 0;
        while (unprocessed() > 0) {
            claimed += kafkaOutboxPublisher.publishBatch();
        }
        return claimed;
    }

    private void relayDue() {
        jdbc.update(
                "update event_publication set next_attempt_at = ? where processed_at is null",
                LocalDateTime.of(2026, 1, 1, 0, 0));
        relay.relay();
        EventExecutorIdle.waitFor(eventRecoveryExecutor);
    }

    private void sendRaw(String payload) {
        try {
            new KafkaTemplate<>(producers)
                    .send(TOPIC, String.valueOf(member), payload)
                    .get(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private void awaitHandled(Integer growthRows, Integer plans, Integer weights) {
        await().atMost(Duration.ofSeconds(30))
                .untilAsserted(
                        () -> assertThat(handled()).containsExactly(growthRows, plans, weights));
    }

    private List<Integer> handled() {
        return List.of("growth_record", "program", "weight_record").stream()
                .map(
                        table ->
                                jdbc.queryForObject(
                                        "select count(*) from " + table + " where member_id = ?",
                                        Integer.class,
                                        member))
                .toList();
    }

    private List<String> handlerIds() {
        return jdbc.queryForList("select handler_id from event_publication", String.class);
    }

    private int unprocessed() {
        return jdbc.queryForObject(
                "select count(*) from event_publication where processed_at is null", Integer.class);
    }

    private int attempts() {
        return jdbc.queryForObject("select attempts from event_publication", Integer.class);
    }

    private void onboard() {
        onboarding.completeOnboarding(
                member,
                new ProfileCommand(
                        "꾸기친구",
                        HealthGoal.MAINTAIN,
                        Gender.MALE,
                        LocalDate.of(1998, 3, 2),
                        new BigDecimal("175.0"),
                        new BigDecimal("70.0"),
                        ActivityLevel.LIGHT));
    }
}

package com.ssafy.kkugi.global.event;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noMethods;
import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.member.application.MemberOnboardingService;
import com.ssafy.kkugi.domain.member.application.MemberRegistrar;
import com.ssafy.kkugi.domain.member.application.ProfileCommand;
import com.ssafy.kkugi.domain.member.application.SocialIdentity;
import com.ssafy.kkugi.domain.member.model.ActivityLevel;
import com.ssafy.kkugi.domain.member.model.Gender;
import com.ssafy.kkugi.domain.member.model.HealthGoal;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

// ADR-0036 T1·T2. 이벤트 대기열이 찬 동안 연결 풀(10개)보다 많은 온보딩이 겹쳐도, 요청 스레드가 연결을 쥔 채 두 번째 연결을 기다리지 않는다.
// 고치기 전에는 요청 스레드가 Coaching 핸들러를 직접 돌려 서로의 연결을 기다렸다.
@SpringBootTest(properties = "spring.datasource.hikari.connection-timeout=3000")
class EventExecutorSaturationTest {

    private static final int CONCURRENT = 20;

    @Autowired private MemberRegistrar memberRegistrar;
    @Autowired private MemberOnboardingService onboarding;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ThreadPoolTaskExecutor eventExecutor;

    private final List<Long> members = new ArrayList<>();

    @AfterEach
    void removeRows() {
        for (Long member : members) {
            GrowthStartPublications.deleteAfterIdle(jdbc, eventExecutor, member);
        }
    }

    // T1
    @Test
    void 대기열이_차도_요청은_두_번째_연결을_기다리지_않는다() throws Exception {
        for (int i = 0; i < CONCURRENT; i++) {
            String id = "saturation-" + UUID.randomUUID();
            members.add(
                    memberRegistrar
                            .register(new SocialIdentity(SocialProvider.EMAIL_DEV, id, id))
                            .getId());
        }
        CountDownLatch release = new CountDownLatch(1);
        try (ExecutorService requests = Executors.newFixedThreadPool(CONCURRENT)) {
            fillQueue(release);
            CyclicBarrier start = new CyclicBarrier(CONCURRENT);
            List<Future<Duration>> calls = new ArrayList<>();
            for (Long member : members) {
                calls.add(
                        requests.submit(
                                () -> {
                                    start.await(10, TimeUnit.SECONDS);
                                    Instant began = Instant.now();
                                    onboarding.completeOnboarding(member, profile());
                                    return Duration.between(began, Instant.now());
                                }));
            }
            for (Future<Duration> call : calls) {
                // 연결을 얻지 못한 요청은 3초를 기다린다
                assertThat(call.get(30, TimeUnit.SECONDS)).isLessThan(Duration.ofSeconds(3));
            }
        } finally {
            release.countDown();
        }
        EventExecutorIdle.waitFor(eventExecutor);

        // 바로 전달되지 않은 이벤트는 핸들러마다 발행 기록에 남아 릴레이를 기다린다
        assertThat(pending()).isEqualTo(3 * CONCURRENT);
    }

    // T2
    @Test
    void 이벤트_핸들러는_비동기_표시로_실행기를_쓰지_않는다() {
        JavaClasses classes =
                new ClassFileImporter()
                        .withImportOption(new ImportOption.DoNotIncludeTests())
                        .importPackages("com.ssafy.kkugi");

        String reason = "대기열이 차면 요청 스레드가 연결을 쥔 채 직접 실행한다. @DurableEventHandler를 쓴다(ADR-0035)";
        noMethods().should().beAnnotatedWith(Async.class).because(reason).check(classes);
        noClasses().should().beAnnotatedWith(Async.class).because(reason).check(classes);
    }

    private void fillQueue(CountDownLatch release) {
        EventExecutorIdle.waitFor(eventExecutor);
        ThreadPoolExecutor pool = eventExecutor.getThreadPoolExecutor();
        for (int i = 0; i < pool.getCorePoolSize(); i++) {
            eventExecutor.execute(
                    () -> {
                        try {
                            release.await(60, TimeUnit.SECONDS);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                    });
        }
        while (pool.getQueue().remainingCapacity() > 0) {
            eventExecutor.execute(() -> {});
        }
    }

    private long pending() {
        List<String> payloads =
                jdbc.queryForList(
                        "select payload from event_publication where processed_at is null",
                        String.class);
        return payloads.stream()
                .filter(
                        payload ->
                                members.stream()
                                        .anyMatch(
                                                member ->
                                                        payload.replace("\\", "")
                                                                .contains(
                                                                        "\"memberId\":"
                                                                                + member
                                                                                + ",")))
                .count();
    }

    private static ProfileCommand profile() {
        return new ProfileCommand(
                "꾸기친구",
                HealthGoal.MAINTAIN,
                Gender.MALE,
                LocalDate.of(1998, 3, 2),
                new BigDecimal("175.0"),
                new BigDecimal("70.0"),
                ActivityLevel.LIGHT);
    }
}

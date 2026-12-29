package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;

import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingService;
import com.ssafy.kkugi.domain.member.application.MemberProfileQueryService;
import com.ssafy.kkugi.domain.member.application.MemberProfileService;
import com.ssafy.kkugi.domain.member.application.MemberRegistrar;
import com.ssafy.kkugi.domain.member.application.ProfileCommand;
import com.ssafy.kkugi.domain.member.application.ProfileUpdateCommand;
import com.ssafy.kkugi.domain.member.application.SocialIdentity;
import com.ssafy.kkugi.domain.member.model.ActivityLevel;
import com.ssafy.kkugi.domain.member.model.Gender;
import com.ssafy.kkugi.domain.member.model.HealthGoal;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import com.ssafy.kkugi.global.event.EventExecutorIdle;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

/**
 * 코칭 계획을 만드는 사이에 회원이 건강 목표를 고쳐도, 새 목표로 만든 계획이거나 재계산 안내가 켜져 있는지 MySQL 8.4에서 본다. 온보딩은 커밋 뒤 이벤트 스레드에서
 * 계획을 만들기 때문에 프로필 수정과 겹칠 수 있다.
 *
 * <p>Docker가 필요하므로 기본 빌드에서 빼고 {@code ./gradlew mysqlTest}로 돌린다.
 */
@Tag("mysql")
@Testcontainers
@SpringBootTest
@TestPropertySource(
        properties = {"spring.flyway.enabled=true", "spring.jpa.hibernate.ddl-auto=none"})
class CoachingPlanProfileChangeConcurrencyIT {

    @Container @ServiceConnection
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");

    @Autowired private MemberRegistrar registrar;
    @Autowired private MemberOnboardingService onboarding;
    @Autowired private ThreadPoolTaskExecutor eventExecutor;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private MemberProfileService profiles;
    @Autowired private CoachingPlanService plans;
    // 동작은 그대로 두고 붙잡는 데만 쓴다
    @MockitoSpyBean private MemberProfileQueryService profileQueries;

    @Test
    void 혼자_계획이_생긴_뒤_목표를_고치면_안내가_켜진다() {
        long member = register();
        onboarding.completeOnboarding(member, profile("꾸기친구", HealthGoal.LOSE));
        EventExecutorIdle.waitFor(eventExecutor);
        changeGoalToGain(member);
        assertThat(lostChange(member)).isEmpty();
    }

    @Test
    void 혼자_목표를_고치지_않으면_안내가_꺼져_있다() {
        long member = register();
        onboarding.completeOnboarding(member, profile("꾸기친구", HealthGoal.LOSE));
        EventExecutorIdle.waitFor(eventExecutor);

        assertThat(plans.current(member).isRecalcPending()).isFalse();
    }

    // 계획 INSERT가 늦어진 상황이다. 프로필은 옛 값으로 읽었고 아직 쓰지 못했다. 서비스와 저장소는 바꾸지 않는다
    @RepeatedTest(value = 3, name = "{displayName} {currentRepetition}")
    void 겹쳐_계획을_만드는_사이_목표를_고쳐도_변경이_사라지지_않는다() throws Exception {
        long member = register();
        try (Connection holder = root();
                Connection monitor = root()) {
            holder.setAutoCommit(false);
            holder.createStatement()
                    .executeQuery(
                            "select id from program where open_member_id = "
                                    + member
                                    + " for update");
            onboarding.completeOnboarding(member, profile("꾸기친구", HealthGoal.LOSE));
            await().atMost(Duration.ofSeconds(20))
                    .until(() -> lockWaits(monitor, "insert into program%") == 1);
            changeGoalToGain(member);
            holder.rollback();
        }
        EventExecutorIdle.waitFor(eventExecutor);
        assertThat(lostChange(member)).isEmpty();
    }

    // 계획을 저장하고 프로필도 다시 읽었지만 아직 커밋하지 않은 때다. 고친 쪽이 그 커밋을 기다렸다가 안내를 켜야 한다
    @RepeatedTest(value = 3, name = "{displayName} {currentRepetition}")
    void 겹쳐_계획을_커밋하기_직전에_목표를_고쳐도_변경이_사라지지_않는다() throws Exception {
        CountDownLatch rechecked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        doAnswer(
                        invocation -> {
                            Object read = invocation.callRealMethod();
                            if (insidePlanCreation()) {
                                rechecked.countDown();
                                release.await(20, TimeUnit.SECONDS);
                            }
                            return read;
                        })
                .when(profileQueries)
                .findProfile(anyLong());
        long member = register();
        ExecutorService threads = Executors.newSingleThreadExecutor();
        try (Connection monitor = root()) {
            onboarding.completeOnboarding(member, profile("꾸기친구", HealthGoal.LOSE));
            if (!rechecked.await(20, TimeUnit.SECONDS)) {
                throw new IllegalStateException("계획 저장까지 가지 못해 겹침을 만들지 못했다");
            }
            CompletableFuture<Void> change =
                    CompletableFuture.runAsync(() -> changeGoalToGain(member), threads);
            await().atMost(Duration.ofSeconds(10))
                    .until(() -> change.isDone() || lockWaits(monitor, "%program%") > 0);
            release.countDown();
            change.get(20, TimeUnit.SECONDS);
        } finally {
            release.countDown();
            threads.shutdownNow();
        }
        EventExecutorIdle.waitFor(eventExecutor);
        assertThat(lostChange(member)).isEmpty();
    }

    // 잠금으로 늦추지 않고, 온보딩 응답 직후 바로 고친다
    @RepeatedTest(value = 3, name = "{displayName} {currentRepetition}")
    void 겹쳐_온보딩_직후_바로_고쳐도_변경이_사라지지_않는다() {
        List<String> lost = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            long member = register();
            onboarding.completeOnboarding(member, profile("꾸기친구", HealthGoal.LOSE));
            changeGoalToGain(member);
            EventExecutorIdle.waitFor(eventExecutor);
            lost.addAll(lostChange(member));
        }
        assertThat(lost.size()).as("100명 중 목표 변경이 사라진 회원 수").isZero();
    }

    /** 계획이 옛 목표로 만들어졌는데 재계산 안내도 꺼져 있으면 변경이 사라진 것이다. */
    private List<String> lostChange(long member) {
        CoachingPlan plan = plans.current(member);
        String current = profiles.getProfile(member).getProfile().getHealthGoal().name();
        String used = plan.getCalcInput().healthGoal().name();
        return current.equals(used) || plan.isRecalcPending()
                ? List.of()
                : List.of(
                        "프로필="
                                + current
                                + ", 계획="
                                + used
                                + ", kcal="
                                + plan.getTargetKcal()
                                + ", 재계산 안내=꺼짐");
    }

    private void changeGoalToGain(long member) {
        profiles.updateProfile(
                member,
                new ProfileUpdateCommand(
                        "꾸기친구",
                        HealthGoal.GAIN,
                        Gender.MALE,
                        LocalDate.of(1998, 3, 2),
                        new BigDecimal("175.0"),
                        ActivityLevel.LIGHT));
    }

    private static Connection root() throws Exception {
        return DriverManager.getConnection(MYSQL.getJdbcUrl(), "root", MYSQL.getPassword());
    }

    /** 계획을 만드는 트랜잭션만 READ_COMMITTED다. */
    private static boolean insidePlanCreation() {
        return Integer.valueOf(Connection.TRANSACTION_READ_COMMITTED)
                .equals(TransactionSynchronizationManager.getCurrentTransactionIsolationLevel());
    }

    private static int lockWaits(Connection monitor, String query) throws Exception {
        try (var statement =
                monitor.prepareStatement(
                        "select count(*) from information_schema.innodb_trx"
                                + " where trx_state = 'LOCK WAIT' and lower(trx_query) like ?")) {
            statement.setString(1, query);
            try (var rows = statement.executeQuery()) {
                rows.next();
                return rows.getInt(1);
            }
        }
    }

    private long register() {
        String id = "race-" + UUID.randomUUID();
        return registrar.register(new SocialIdentity(SocialProvider.EMAIL_DEV, id, id)).getId();
    }

    private static ProfileCommand profile(String nickname, HealthGoal goal) {
        return new ProfileCommand(
                nickname,
                goal,
                Gender.MALE,
                LocalDate.of(1998, 3, 2),
                new BigDecimal("175.0"),
                new BigDecimal("70.0"),
                ActivityLevel.LIGHT);
    }
}

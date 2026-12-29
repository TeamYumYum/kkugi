package com.ssafy.kkugi.domain.growth.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.coaching.application.CoachingPlanService;
import com.ssafy.kkugi.domain.coaching.application.StartWeightService;
import com.ssafy.kkugi.domain.growth.application.BadgeNotifier;
import com.ssafy.kkugi.domain.growth.application.GrowthRecorder;
import com.ssafy.kkugi.domain.growth.application.GrowthService;
import com.ssafy.kkugi.domain.growth.application.GrowthToday;
import com.ssafy.kkugi.domain.growth.model.GrowthMemberLockRepository;
import com.ssafy.kkugi.domain.growth.model.GrowthRecord;
import com.ssafy.kkugi.domain.growth.model.GrowthRecordRepository;
import com.ssafy.kkugi.domain.member.application.MemberClock;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingService;
import com.ssafy.kkugi.domain.member.application.MemberRegistrar;
import com.ssafy.kkugi.domain.member.application.MemberWithdrawer;
import com.ssafy.kkugi.domain.member.application.ProfileCommand;
import com.ssafy.kkugi.domain.member.application.SocialIdentity;
import com.ssafy.kkugi.domain.member.event.MemberOnboarded;
import com.ssafy.kkugi.domain.member.model.ActivityLevel;
import com.ssafy.kkugi.domain.member.model.Gender;
import com.ssafy.kkugi.domain.member.model.HealthGoal;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import com.ssafy.kkugi.global.config.AsyncEventConfig;
import com.ssafy.kkugi.global.event.EventExecutorIdle;
import com.ssafy.kkugi.global.event.EventRetry;
import com.ssafy.kkugi.global.event.GrowthStartPublications;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.invocation.InvocationOnMock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

/**
 * 플랜 S15P31E101-816 T5~T12. 실제 온보딩이 발행 기록을 거쳐 Growth 시작에 닿는 경로를 운영과 같은 MySQL 8.4에서 본다. 스키마와 뱃지 정의는
 * Flyway가 실제 마이그레이션으로 만든다.
 *
 * <p>테스트 설정은 릴레이의 정기 실행을 끄므로 릴레이를 직접 부른다. 다시 전달할 시각은 기록의 {@code next_attempt_at}을 과거로 옮겨 앞당긴다. 온보딩
 * 시각과 Growth가 보는 오늘은 대역으로 고정한다. 온보딩은 어제 23:59이고 전달은 오늘이다.
 *
 * <p>Docker가 필요하므로 기본 빌드에서 빼고 {@code ./gradlew mysqlTest}로 돌린다. Docker가 없으면 건너뛰지 않고 실패한다.
 */
@Tag("mysql")
@Testcontainers
@SpringBootTest
@TestPropertySource(
        properties = {"spring.flyway.enabled=true", "spring.jpa.hibernate.ddl-auto=none"})
class MemberOnboardedGrowthDurableMysqlIT {

    @Container @ServiceConnection
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");

    private static final String HANDLER = GrowthStartPublications.HANDLER;
    private static final LocalDateTime ONBOARDED_AT = LocalDateTime.of(2026, 10, 20, 23, 59);
    private static final LocalDate ONBOARDED_ON = LocalDate.of(2026, 10, 20);
    private static final LocalDate DELIVERED_ON = LocalDate.of(2026, 10, 21);

    /** 2026-10-12는 월요일이다. */
    private static final LocalDate STORED_WEEK = LocalDate.of(2026, 10, 12);

    /** 온보딩 한 번이 실행기에 넣는 작업 수. Growth 전달 하나와 Coaching 일반 핸들러 둘이다 */
    private static final int TASKS_PER_ONBOARDING = 3;

    /** 온보딩 트랜잭션 안, 커밋 직전에 끼어드는 지점(T5) */
    static class BeforeCommit {
        volatile Runnable action = () -> {};

        @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
        public void on(MemberOnboarded event) {
            action.run();
        }
    }

    @TestConfiguration
    static class Hooks {
        @Bean
        BeforeCommit beforeCommit() {
            return new BeforeCommit();
        }
    }

    @Autowired private BeforeCommit beforeCommit;
    @Autowired private MemberRegistrar memberRegistrar;
    @Autowired private MemberOnboardingService onboardingService;
    @Autowired private MemberWithdrawer memberWithdrawer;
    @Autowired private MemberOnboardedHandler handler;
    @Autowired private GrowthService growthService;
    @Autowired private GrowthRecordRepository growthRecords;
    @Autowired private ThreadPoolTaskExecutor eventExecutor;
    @Autowired private ThreadPoolTaskExecutor eventRecoveryExecutor;
    @Autowired private EntityManager entityManager;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ApplicationContext context;
    @MockitoBean private MemberClock memberClock;
    @MockitoBean private GrowthToday growthToday;
    // 실제 구현을 돌려 알림함에 남는 것까지 본다. 발송은 테스트 설정에서 꺼져 있다
    @MockitoSpyBean private BadgeNotifier badgeNotifier;
    @MockitoSpyBean private GrowthRecorder recorder;
    @MockitoSpyBean private EventRetry retry;
    // 잠금 행이 없는 회원의 생성 경합을 겹치게 하고, 유일 제약 위반을 센다(T7)
    @MockitoSpyBean private GrowthMemberLockRepository memberLockRepository;
    // Coaching 온보딩 핸들러 둘이 부르는 곳이다. 핸들러마다 몇 번, 어느 스레드에서 돌았는지 본다
    @MockitoSpyBean private CoachingPlanService planService;
    @MockitoSpyBean private StartWeightService startWeightService;

    private long member;

    @BeforeEach
    void setUp() {
        given(memberClock.now()).willReturn(ONBOARDED_AT);
        given(memberClock.today()).willReturn(ONBOARDED_ON);
        given(growthToday.get()).willReturn(DELIVERED_ON);
        String providerUserId = "onboarding-durable-" + UUID.randomUUID();
        member =
                memberRegistrar
                        .register(
                                new SocialIdentity(
                                        SocialProvider.EMAIL_DEV, providerUserId, providerUserId))
                        .getId();
    }

    @AfterEach
    void clean() {
        beforeCommit.action = () -> {};
        // 남은 전달이 정리 뒤에 행을 다시 만들지 않게 두 실행기가 빌 때까지 기다린다
        EventExecutorIdle.waitFor(eventRecoveryExecutor);
        GrowthStartPublications.deleteAfterIdle(jdbc, eventExecutor, member);
        for (String table :
                List.of(
                        "member_notification",
                        "member_badge",
                        "growth_daily_judgment",
                        "growth_weekly_judgment",
                        "growth_record",
                        "growth_member_lock",
                        "weight_record",
                        "program")) {
            jdbc.update("delete from " + table + " where member_id = ?", member);
        }
    }

    // T5
    @Test
    void 온보딩과_발행_기록이_함께_남는다() {
        AtomicInteger onboardedInside = new AtomicInteger();
        AtomicInteger publishedInside = new AtomicInteger();
        beforeCommit.action =
                () -> {
                    entityManager.flush();
                    onboardedInside.set(onboarded());
                    publishedInside.set(publications().size());
                    throw new IllegalStateException("테스트가 일부러 낸 커밋 전 실패");
                };
        assertThatThrownBy(this::onboard).isInstanceOf(IllegalStateException.class);
        EventExecutorIdle.waitFor(eventExecutor);

        // 실패한 시점에는 둘 다 쓰여 있었고, 롤백되어 둘 다 사라졌다
        assertThat(onboardedInside).hasValue(1);
        assertThat(publishedInside).hasValue(1);
        assertThat(onboarded()).isZero();
        assertThat(publications()).isEmpty();
        verify(recorder, never()).start(any(), any());

        // 커밋 전에는 다른 연결에서 둘 다 보이지 않고, 커밋하면 둘 다 보인다
        AtomicInteger visibleOutside = new AtomicInteger(-1);
        beforeCommit.action =
                () -> {
                    entityManager.flush();
                    CompletableFuture.runAsync(
                                    () -> visibleOutside.set(onboarded() + publications().size()))
                            .join();
                };
        onboard();
        assertThat(visibleOutside).hasValue(0);
        assertThat(onboarded()).isEqualTo(1);
        assertThat(publications()).hasSize(1);

        // MySQL JSON 칸의 본문이 되읽혀 성장 시작까지 닿는다
        EventExecutorIdle.waitFor(eventExecutor);
        assertProcessed(1);
        assertStartedOnce();
    }

    // T6. 온보딩은 어제 23:59이고 전달은 오늘이다
    @Test
    void 즉시_전달이_빠지고_날짜가_지나도_온보딩_날짜로_시작한다() throws Exception {
        loseImmediateDelivery();

        // 온보딩은 커밋되었지만 전달은 사라졌다
        assertThat(onboarded()).isEqualTo(1);
        assertThat(publication().processedAt()).isNull();
        assertThat(rows("growth_record")).isZero();

        makeDue();
        relay();

        assertStartedOnce();
        assertProcessed(2);
    }

    // T7. 차례로 두 번. 사이에 판정이 반영되어도 스트릭을 되돌리지 않는다
    @Test
    void 같은_이벤트가_두_번_와도_성장_기록은_하나다_차례로() {
        onboard();
        EventExecutorIdle.waitFor(eventExecutor);
        assertStartedOnce();
        growthService.applyDailyResult(member, ONBOARDED_ON, true);

        handler.on(event());

        verify(recorder, times(2)).start(member, ONBOARDED_ON);
        assertStartedOnce();
        assertThat(dietStreak()).isEqualTo(1);
        assertProcessed(1);
    }

    // T7. 커밋 직후 전달이 5초를 넘겨 릴레이의 전달과 겹친 상황이다
    @Test
    void 같은_이벤트가_두_번_와도_성장_기록은_하나다_동시에() {
        growthService.applyDailyResult(member, ONBOARDED_ON, true);

        deliverTwiceAtOnce();

        assertStartedOnce();
        // 시작 전에 보관된 판정도 두 번 세지 않는다
        assertThat(dietStreak()).isEqualTo(1);
        assertProcessed(2);
    }

    // T7. 보관된 판정이 없는 새 회원이라 잠금 행도 없는 채로 두 전달이 겹친 상황이다
    @Test
    void 같은_이벤트가_두_번_와도_성장_기록은_하나다_잠금_행도_없을_때_동시에() {
        CyclicBarrier bothChecked = new CyclicBarrier(2);
        AtomicInteger calls = new AtomicInteger();
        List<Boolean> checks = new CopyOnWriteArrayList<>();
        doAnswer(
                        invocation -> {
                            int call = calls.incrementAndGet();
                            boolean exists = (boolean) callRealLockRepository(invocation);
                            checks.add(exists);
                            // 두 전달의 첫 확인만 서로를 기다린다. 경합에서 진 쪽의 재확인은 세 번째다
                            if (call <= 2) {
                                bothChecked.await(10, TimeUnit.SECONDS);
                            }
                            return exists;
                        })
                .when(memberLockRepository)
                .existsByMemberId(member);
        List<String> violations = new CopyOnWriteArrayList<>();
        doAnswer(
                        invocation -> {
                            try {
                                return callRealLockRepository(invocation);
                            } catch (DataIntegrityViolationException e) {
                                violations.add(e.getMostSpecificCause().getMessage());
                                throw e;
                            }
                        })
                .when(memberLockRepository)
                .saveAndFlush(any());
        assertThat(rows("growth_member_lock")).isZero();

        deliverTwiceAtOnce();

        // 두 전달이 모두 "잠금 행 없음"을 보았고, 진 쪽은 유일 제약에 걸린 뒤 상대가 만든 행을 보았다
        assertThat(bothChecked.isBroken()).isFalse();
        assertThat(checks).containsExactly(false, false, true);
        assertThat(violations)
                .singleElement()
                .asString()
                .contains("uk_growth_member_lock_member_id");
        assertStartedOnce();
        assertThat(rows("growth_member_lock")).isEqualTo(1);
        assertProcessed(2);
    }

    // T7. 시작을 커밋한 뒤 처리됨 표시 전에 서버가 꺼지면 같은 기록이 다시 온다
    @Test
    void 같은_이벤트가_두_번_와도_성장_기록은_하나다_표시가_빠진_뒤() {
        onboard();
        EventExecutorIdle.waitFor(eventExecutor);
        assertStartedOnce();
        growthService.applyDailyResult(member, ONBOARDED_ON, true);

        loseProcessedMark();
        relay();

        verify(recorder, times(2)).start(member, ONBOARDED_ON);
        assertStartedOnce();
        assertThat(dietStreak()).isEqualTo(1);
        assertProcessed(2);
    }

    // T8, D7
    @Test
    void 탈퇴한_뒤_늦게_와도_Growth_행을_만들지_않는다() throws Exception {
        growthService.applyWeeklyResult(member, STORED_WEEK, true);
        loseImmediateDelivery();
        memberWithdrawer.withdraw(member);
        EventExecutorIdle.waitFor(eventExecutor);
        assertNoGrowthRows();

        makeDue();
        relay();

        // 전달은 실제로 시작까지 들어갔고, 아무것도 남기지 않고 정상으로 끝났다
        verify(recorder).start(member, ONBOARDED_ON);
        assertNoGrowthRows();
        assertThat(inboxKeys()).isEmpty();
        assertProcessed(2);
    }

    // T9. 쓰기까지 마친 뒤 트랜잭션 안에서 실패하게 해, 실패한 시도의 쓰기가 남지 않는 것도 본다
    @Test
    void 시작이_실패하면_다시_전달된다() {
        failFirstStartAfterWrite();

        onboard();
        EventExecutorIdle.waitFor(eventExecutor);

        assertThat(onboarded()).isEqualTo(1);
        verify(recorder, times(1)).start(member, ONBOARDED_ON);
        assertThat(rows("growth_record")).isZero();
        Publication failed = publication();
        assertThat(failed.processedAt()).isNull();
        assertThat(failed.attempts()).isEqualTo(1);
        assertThat(failed.nextAttemptAt()).isEqualTo(failed.createdAt().plusSeconds(5));

        makeDue();
        relay();

        verify(recorder, times(2)).start(member, ONBOARDED_ON);
        assertStartedOnce();
        assertProcessed(2);
    }

    // T10. 차례로 두 번
    @Test
    void 중복_전달에도_보관된_판정의_뱃지와_알림은_한_번이다_차례로() {
        growthService.applyWeeklyResult(member, STORED_WEEK, true);
        onboard();
        EventExecutorIdle.waitFor(eventExecutor);
        assertMilestoneOnce();

        handler.on(event());

        verify(recorder, times(2)).start(member, ONBOARDED_ON);
        assertMilestoneOnce();
        assertProcessed(1);
    }

    // T10. 동시에 두 번
    @Test
    void 중복_전달에도_보관된_판정의_뱃지와_알림은_한_번이다_동시에() {
        growthService.applyWeeklyResult(member, STORED_WEEK, true);

        deliverTwiceAtOnce();

        assertMilestoneOnce();
        assertProcessed(2);
    }

    // T11, D8. 요청 스레드가 온보딩을 커밋할 때 대기열이 차 있으면, 요청 스레드는 Growth 핸들러를 부르지 않는다
    @Test
    void queue가_차면_요청은_끝나고_릴레이가_시작한다() throws Exception {
        List<String> coachingThreads = recordCoachingThreads();
        String requestThread = Thread.currentThread().getName();
        assertThat(requestThread).doesNotStartWith(AsyncEventConfig.THREAD_NAME_PREFIX);

        withFullQueue(
                () -> {
                    onboard();

                    // 이벤트 스레드는 아직 붙잡혀 있다. 온보딩은 이미 커밋되었고 Growth는 시작하지 않았다
                    assertThat(onboarded()).isEqualTo(1);
                    verify(retry, never()).run(anyString(), any());
                    verify(recorder, never()).start(any(), any());
                    // Coaching 일반 핸들러 둘은 지금처럼 요청 스레드에서 돈다
                    assertThat(coachingThreads)
                            .containsExactlyInAnyOrder(
                                    "plan " + requestThread, "weight " + requestThread);
                });

        // 대기열이 비워진 뒤에도 저절로 시작하지 않고 미처리로 남는다
        verify(recorder, never()).start(any(), any());
        assertThat(rows("growth_record")).isZero();
        assertThat(rows("program")).isEqualTo(1);
        assertThat(rows("weight_record")).isEqualTo(1);
        assertThat(publication().processedAt()).isNull();
        assertThat(publication().attempts()).isEqualTo(1);
        assertThat(publication().nextAttemptAt())
                .isEqualTo(publication().createdAt().plusSeconds(5));

        makeDue();
        relay();

        verify(recorder, times(1)).start(member, ONBOARDED_ON);
        assertStartedOnce();
        assertProcessed(2);
    }

    // T12
    @Test
    void 한_핸들러의_실패가_다른_핸들러를_막지_않는다() {
        failFirstStartAfterWrite();

        onboard();
        EventExecutorIdle.waitFor(eventExecutor);

        assertThat(rows("growth_record")).isZero();
        assertThat(publication().processedAt()).isNull();
        assertThat(rows("program")).isEqualTo(1);
        assertThat(rows("weight_record")).isEqualTo(1);

        makeDue();
        relay();
        EventExecutorIdle.waitFor(eventExecutor);

        assertStartedOnce();
        assertProcessed(2);
        verify(recorder, times(2)).start(member, ONBOARDED_ON);
        // 릴레이는 Growth만 다시 전달했다
        verify(planService, times(1)).ensurePlan(member);
        verify(startWeightService, times(1)).recordStartWeight(member);
    }

    private void onboard() {
        onboardingService.completeOnboarding(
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

    private MemberOnboarded event() {
        return new MemberOnboarded(member, ONBOARDED_ON);
    }

    /** 첫 시작은 쓰기까지 마친 뒤 트랜잭션 안에서 실패하고, 다음부터는 정상이다(T9, T12) */
    private void failFirstStartAfterWrite() {
        doAnswer(
                        invocation -> {
                            invocation.callRealMethod();
                            throw new IllegalStateException("테스트가 일부러 낸 시작 실패");
                        })
                .doCallRealMethod()
                .when(recorder)
                .start(eq(member), any());
    }

    /**
     * 커밋 직후 전달과 릴레이의 전달이 겹치게 한다. 두 전달은 핸들러 입구와 Growth 쓰기 직전에서 서로를 기다린 뒤에야 나아간다. 앞의 장벽은 두 전달이 함께
     * 핸들러에 들어온 것까지만 보장한다. 잠금 행을 만드는 경합은 겹치게 하지 않는다. 뒤의 장벽은 회원별 잠금을 잡고 성장 기록을 만드는 경합을 겹치게 한다. 한쪽만
     * 들어오면 장벽이 시간 초과로 깨져 테스트가 실패한다.
     */
    private void deliverTwiceAtOnce() {
        CyclicBarrier bothEntered = new CyclicBarrier(2);
        CyclicBarrier bothWriting = new CyclicBarrier(2);
        AtomicInteger finished = new AtomicInteger();
        doAnswer(
                        invocation -> {
                            bothEntered.await(10, TimeUnit.SECONDS);
                            Object result = invocation.callRealMethod();
                            finished.incrementAndGet();
                            return result;
                        })
                .when(retry)
                .run(anyString(), any());
        doAnswer(
                        invocation -> {
                            bothWriting.await(10, TimeUnit.SECONDS);
                            return invocation.callRealMethod();
                        })
                .when(recorder)
                .start(eq(member), any());

        onboard();
        await().atMost(Duration.ofSeconds(5)).until(() -> bothEntered.getNumberWaiting() == 1);
        makeDue();
        relay();
        EventExecutorIdle.waitFor(eventExecutor);

        assertThat(bothEntered.isBroken()).isFalse();
        assertThat(bothWriting.isBroken()).isFalse();
        verify(recorder, times(2)).start(member, ONBOARDED_ON);
        // 두 전달 모두 예외 없이 끝났다
        assertThat(finished).hasValue(2);
    }

    /** spy가 감싼 실제 저장소를 부른다. 저장소는 인터페이스 spy라 {@code callRealMethod}를 쓸 수 없다 */
    private Object callRealLockRepository(InvocationOnMock invocation) throws Throwable {
        return mockingDetails(memberLockRepository)
                .getMockCreationSettings()
                .getDefaultAnswer()
                .answer(invocation);
    }

    /**
     * 서버가 커밋 직후 꺼진 상황을 만든다. 이벤트 작업자를 모두 붙잡아 두고 온보딩해 커밋 뒤 작업이 메모리 대기열에만 있게 한 뒤, 대기열을 비운다. 서버가 꺼지면
     * 대기열이 사라지는 것과 같다.
     */
    private void loseImmediateDelivery() throws InterruptedException {
        whileWorkersHeld(
                () -> {
                    onboard();
                    // 사라질 작업이 실제로 대기열에 있었다
                    ThreadPoolExecutor pool = eventExecutor.getThreadPoolExecutor();
                    assertThat(pool.getQueue()).hasSize(TASKS_PER_ONBOARDING);
                    pool.getQueue().clear();
                });
        verify(recorder, never()).start(any(), any());
    }

    /** 이벤트 작업자를 모두 붙잡고 대기열을 끝까지 채운 채, 부른 스레드에서 작업을 돌린다 */
    private void withFullQueue(Runnable task) throws InterruptedException {
        whileWorkersHeld(
                () -> {
                    ThreadPoolExecutor pool = eventExecutor.getThreadPoolExecutor();
                    while (pool.getQueue().remainingCapacity() > 0) {
                        eventExecutor.execute(() -> {});
                    }
                    assertThat(pool.getQueue()).isNotEmpty();
                    task.run();
                    // 작업이 도는 동안 대기열은 계속 차 있었다
                    assertThat(pool.getQueue().remainingCapacity()).isZero();
                });
    }

    private void whileWorkersHeld(Runnable task) throws InterruptedException {
        EventExecutorIdle.waitFor(eventExecutor);
        ThreadPoolExecutor pool = eventExecutor.getThreadPoolExecutor();
        CountDownLatch occupied = new CountDownLatch(pool.getCorePoolSize());
        CountDownLatch release = new CountDownLatch(1);
        try {
            for (int worker = 0; worker < pool.getCorePoolSize(); worker++) {
                eventExecutor.execute(
                        () -> {
                            occupied.countDown();
                            awaitQuietly(release);
                        });
            }
            assertThat(occupied.await(10, TimeUnit.SECONDS)).isTrue();
            task.run();
        } finally {
            release.countDown();
            EventExecutorIdle.waitFor(eventExecutor);
        }
    }

    private static void awaitQuietly(CountDownLatch latch) {
        try {
            latch.await(30, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    /** Coaching 온보딩 핸들러 둘이 어느 스레드에서 돌았는지 모은다 */
    private List<String> recordCoachingThreads() {
        List<String> threads = new CopyOnWriteArrayList<>();
        doAnswer(
                        invocation -> {
                            threads.add("plan " + Thread.currentThread().getName());
                            return invocation.callRealMethod();
                        })
                .when(planService)
                .ensurePlan(anyLong());
        doAnswer(
                        invocation -> {
                            threads.add("weight " + Thread.currentThread().getName());
                            return invocation.callRealMethod();
                        })
                .when(startWeightService)
                .recordStartWeight(anyLong());
        return threads;
    }

    /** 다음 시도 시각이 지난 것으로 만든다 */
    private void makeDue() {
        assertThat(
                        jdbc.update(
                                "update event_publication set next_attempt_at = ?"
                                        + " where handler_id = ? and processed_at is null"
                                        + " and json_extract(payload, '$.memberId') = ?",
                                LocalDateTime.of(2026, 1, 1, 0, 0),
                                HANDLER,
                                member))
                .isEqualTo(1);
    }

    /** 시작은 커밋되었는데 처리됨 표시가 남지 않은 상태로 되돌리고, 다시 전달할 차례로 만든다 */
    private void loseProcessedMark() {
        assertThat(
                        jdbc.update(
                                "update event_publication set processed_at = null"
                                        + " where handler_id = ? and processed_at is not null"
                                        + " and json_extract(payload, '$.memberId') = ?",
                                HANDLER,
                                member))
                .isEqualTo(1);
        makeDue();
    }

    /** 릴레이 한 회차를 돌리고 넘긴 전달이 끝날 때까지 기다린다. 릴레이는 global.event 밖에서 보이지 않으므로 빈 이름으로 부른다 */
    private void relay() {
        Integer submitted =
                ReflectionTestUtils.invokeMethod(context.getBean("eventPublicationRelay"), "relay");
        assertThat(submitted).isEqualTo(1);
        EventExecutorIdle.waitFor(eventRecoveryExecutor);
    }

    /** 성장 기록이 하나이고, 시작일이 전달한 날이 아니라 온보딩 날짜다 */
    private void assertStartedOnce() {
        assertThat(
                        jdbc.queryForList(
                                "select started_on from growth_record where member_id = ?",
                                LocalDate.class,
                                member))
                .containsExactly(ONBOARDED_ON);
    }

    /** 보관된 한 주 달성으로 운동 1주 뱃지와 알림을 한 번만 받았다 */
    private void assertMilestoneOnce() {
        assertStartedOnce();
        assertThat(growthRecord().getWorkoutStreak().getCurrent()).isEqualTo(1);
        long badge =
                jdbc.queryForObject(
                        "select id from badge where category = 'WORKOUT'"
                                + " and condition_kind = 'STREAK_WEEKS' and threshold = 1",
                        Long.class);
        assertThat(
                        jdbc.queryForList(
                                "select badge_id from member_badge where member_id = ?",
                                Long.class,
                                member))
                .containsExactly(badge);
        assertThat(inboxKeys()).containsExactly(FirstRecordBadgeAwarded.notificationKey(badge));
        verify(badgeNotifier, times(1)).notifyAwarded(anyLong(), anyLong(), anyString());
    }

    private void assertNoGrowthRows() {
        for (String table :
                List.of(
                        "growth_record",
                        "growth_member_lock",
                        "growth_daily_judgment",
                        "growth_weekly_judgment",
                        "member_badge")) {
            assertThat(rows(table)).as(table).isZero();
        }
    }

    private List<String> inboxKeys() {
        return jdbc.queryForList(
                "select notification_key from member_notification where member_id = ?",
                String.class,
                member);
    }

    private GrowthRecord growthRecord() {
        return growthRecords.findByMemberId(member).orElseThrow();
    }

    private int dietStreak() {
        return growthRecord().getDietStreak().getCurrent();
    }

    private int onboarded() {
        return jdbc.queryForObject(
                "select count(*) from member where id = ? and onboarded_at is not null",
                Integer.class,
                member);
    }

    private int rows(String table) {
        return jdbc.queryForObject(
                "select count(*) from " + table + " where member_id = ?", Integer.class, member);
    }

    private void assertProcessed(int attempts) {
        assertThat(publication().processedAt()).isNotNull();
        assertThat(publication().attempts()).isEqualTo(attempts);
    }

    private Publication publication() {
        List<Publication> rows = publications();
        assertThat(rows).hasSize(1);
        return rows.getFirst();
    }

    private List<Publication> publications() {
        return jdbc.query(
                "select attempts, next_attempt_at, processed_at, created_at from event_publication"
                        + " where handler_id = ? and json_extract(payload, '$.memberId') = ?",
                (rs, n) ->
                        new Publication(
                                rs.getInt("attempts"),
                                rs.getObject("next_attempt_at", LocalDateTime.class),
                                rs.getObject("processed_at", LocalDateTime.class),
                                rs.getObject("created_at", LocalDateTime.class)),
                HANDLER,
                member);
    }

    /** 발행 기록 한 줄에서 테스트가 보는 값이다 */
    private record Publication(
            int attempts,
            LocalDateTime nextAttemptAt,
            LocalDateTime processedAt,
            LocalDateTime createdAt) {}
}

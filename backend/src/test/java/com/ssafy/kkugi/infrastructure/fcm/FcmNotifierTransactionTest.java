package com.ssafy.kkugi.infrastructure.fcm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.growth.event.FirstRecordBadgeAwarded;
import com.ssafy.kkugi.domain.member.model.Member;
import com.ssafy.kkugi.domain.member.model.MemberDeviceRepository;
import com.ssafy.kkugi.domain.member.model.MemberNotificationRepository;
import com.ssafy.kkugi.domain.member.model.MemberRepository;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import com.ssafy.kkugi.global.event.DurableEventPublisher;
import com.ssafy.kkugi.global.event.EventExecutorIdle;
import com.ssafy.kkugi.global.event.FirstRecordBadgePublications;
import jakarta.persistence.EntityManagerFactory;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

// 플랜 S15P31E101-570 T6·T7. 실제 트랜잭션 관리자와 실제 MemberDevices(트랜잭션 프록시 포함)로, 토큰을 부른 쪽 트랜잭션과 따로 읽는지 본다(리뷰
// U1-U3).
// MemberDevices를 mock으로 바꾸면 그 @Transactional이 빠져 롤백 전용 표시를 재현하지 못하므로 저장소만 바꾼다.
@SpringBootTest
class FcmNotifierTransactionTest {

    private static final long MEMBER = 95_701L;
    private static final PushMessage MESSAGE =
            new PushMessage("WEEKLY_REPORT:2026-11-02", "제목", "본문", Map.of());

    @Autowired private FcmNotifier notifier;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private EntityManagerFactory entityManagerFactory;
    @Autowired private ApplicationEventPublisher events;
    @Autowired private DurableEventPublisher durableEvents;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ThreadPoolTaskExecutor eventExecutor;

    @Autowired
    @Qualifier(FcmConfig.PUSH_EXECUTOR)
    private ThreadPoolTaskExecutor firstBadgePushExecutor;

    @MockitoBean private FcmClient client;
    @MockitoBean private MemberDeviceRepository memberDeviceRepository;
    @Autowired private MemberRepository memberRepository;
    @Autowired private MemberNotificationRepository notificationRepository;

    @BeforeEach
    void enable() {
        given(client.enabled()).willReturn(true);
    }

    // 발송은 비동기다. 끝나기 전에 다음 테스트로 넘어가면 다음 테스트의 client에 이 발송이 기록된다
    @AfterEach
    void waitForPush() {
        EventExecutorIdle.waitFor(firstBadgePushExecutor);
    }

    // T6. 부른 쪽 트랜잭션과 다른 읽기 전용 트랜잭션, 다른 EntityManager에서 읽는다. 그래야 자동 플러시가 부른 쪽 엔티티를 더티 체크하지 않는다
    @Test
    void 토큰은_부른_쪽과_다른_읽기_전용_트랜잭션에서_읽는다() {
        AtomicReference<Object> outerEntityManager = new AtomicReference<>();
        AtomicReference<Object> innerEntityManager = new AtomicReference<>();
        AtomicBoolean innerReadOnly = new AtomicBoolean();
        given(memberDeviceRepository.findFcmTokensByMemberId(MEMBER))
                .willAnswer(
                        invocation -> {
                            innerEntityManager.set(
                                    TransactionSynchronizationManager.getResource(
                                            entityManagerFactory));
                            innerReadOnly.set(
                                    TransactionSynchronizationManager
                                            .isCurrentTransactionReadOnly());
                            return List.of("token-1");
                        });

        new TransactionTemplate(transactionManager)
                .executeWithoutResult(
                        status -> {
                            outerEntityManager.set(
                                    TransactionSynchronizationManager.getResource(
                                            entityManagerFactory));
                            notifier.send(MEMBER, MESSAGE);
                        });

        assertThat(innerReadOnly).isTrue();
        assertThat(innerEntityManager.get()).isNotNull().isNotSameAs(outerEntityManager.get());
    }

    // T7. 토큰 조회가 실패해도 부른 쪽 트랜잭션은 롤백 전용이 되지 않고 커밋된다
    @Test
    void 토큰_조회가_실패해도_부른_쪽_트랜잭션은_커밋된다() throws FcmClient.FcmException {
        given(memberDeviceRepository.findFcmTokensByMemberId(MEMBER))
                .willThrow(new IllegalStateException("db down"));
        AtomicBoolean rollbackOnly = new AtomicBoolean(true);

        assertThatCode(
                        () ->
                                new TransactionTemplate(transactionManager)
                                        .executeWithoutResult(
                                                status -> {
                                                    notifier.send(MEMBER, MESSAGE);
                                                    rollbackOnly.set(status.isRollbackOnly());
                                                }))
                .doesNotThrowAnyException();

        assertThat(rollbackOnly).isFalse();
        verify(client, after(200).never()).send(anyList(), anyMap());
    }

    // S15P31E101-603 플랜 T5. 부른 쪽 트랜잭션이 커밋되면 알림함에 남는다. 기기가 없어도 남는다
    @Test
    void 커밋되면_알림함에_남는다() {
        Long memberId = saveMember();
        given(memberDeviceRepository.findFcmTokensByMemberId(memberId)).willReturn(List.of());

        new TransactionTemplate(transactionManager)
                .executeWithoutResult(status -> notifier.send(memberId, MESSAGE));

        assertThat(notificationRepository.findByMemberIdAndNotificationKey(memberId, MESSAGE.key()))
                .isPresent();
    }

    // S15P31E101-603 플랜 T6. 부른 쪽 트랜잭션이 롤백되면 알림함에 남지 않고 보내지도 않는다
    @Test
    void 롤백되면_알림함에_남지_않는다() throws FcmClient.FcmException {
        Long memberId = saveMember();
        given(memberDeviceRepository.findFcmTokensByMemberId(memberId))
                .willReturn(List.of("token-1"));

        new TransactionTemplate(transactionManager)
                .executeWithoutResult(
                        status -> {
                            notifier.send(memberId, MESSAGE);
                            status.setRollbackOnly();
                        });

        assertThat(notificationRepository.findByMemberIdAndNotificationKey(memberId, MESSAGE.key()))
                .isEmpty();
        verify(client, after(200).never()).send(anyList(), anyMap());
    }

    @Test
    void 첫기록_토큰_조회와_푸시는_커밋_후_푸시_스레드에서_실행한다() throws FcmClient.FcmException {
        AtomicReference<Thread> tokenThread = new AtomicReference<>();
        AtomicReference<Thread> sendThread = new AtomicReference<>();
        given(memberDeviceRepository.findFcmTokensByMemberId(MEMBER))
                .willAnswer(
                        invocation -> {
                            tokenThread.set(Thread.currentThread());
                            return List.of("token-1");
                        });
        given(client.send(anyList(), anyMap()))
                .willAnswer(
                        invocation -> {
                            sendThread.set(Thread.currentThread());
                            return List.of(new FcmClient.Delivery("token-1", null));
                        });
        FirstRecordBadgeAwarded event = new FirstRecordBadgeAwarded(MEMBER, 42L, "첫 운동", false);

        new TransactionTemplate(transactionManager)
                .executeWithoutResult(
                        status -> {
                            events.publishEvent(event);
                            verify(memberDeviceRepository, never()).findFcmTokensByMemberId(MEMBER);
                        });

        verify(client, timeout(5_000))
                .send(
                        List.of("token-1"),
                        Map.of(
                                "memberId", String.valueOf(MEMBER),
                                "key", "BADGE:42",
                                "title", "새 뱃지를 받았어요",
                                "body", "첫 운동",
                                "badgeId", "42"));
        assertThat(tokenThread.get()).isNotNull().isNotSameAs(Thread.currentThread());
        assertThat(tokenThread.get().getName()).startsWith("push-");
        await().untilAsserted(() -> assertThat(sendThread.get()).isSameAs(tokenThread.get()));
    }

    @Test
    void 첫기록_롤백_또는_토큰_조회_실패_후에는_발송하지_않는다() throws FcmClient.FcmException {
        given(memberDeviceRepository.findFcmTokensByMemberId(MEMBER))
                .willThrow(new IllegalStateException("db down"));
        FirstRecordBadgeAwarded event = new FirstRecordBadgeAwarded(MEMBER, 42L, "첫 식사", false);
        TransactionTemplate transaction = new TransactionTemplate(transactionManager);
        transaction.executeWithoutResult(
                status -> {
                    events.publishEvent(event);
                    status.setRollbackOnly();
                });
        verify(memberDeviceRepository, after(200).never()).findFcmTokensByMemberId(MEMBER);

        transaction.executeWithoutResult(status -> events.publishEvent(event));

        verify(memberDeviceRepository, timeout(5_000)).findFcmTokensByMemberId(MEMBER);
        verify(client, after(200).never()).send(anyList(), anyMap());
    }

    @Test
    void 첫기록_푸시가_꺼져_있으면_토큰을_조회하지_않는다() throws FcmClient.FcmException {
        given(client.enabled()).willReturn(false);
        FirstRecordBadgeAwarded event = new FirstRecordBadgeAwarded(MEMBER, 42L, "첫 식사", false);

        new TransactionTemplate(transactionManager)
                .executeWithoutResult(status -> events.publishEvent(event));

        verify(memberDeviceRepository, after(200).never()).findFcmTokensByMemberId(MEMBER);
        verify(client, never()).send(anyList(), anyMap());
    }

    private Long saveMember() {
        return memberRepository
                .saveAndFlush(
                        Member.register(SocialProvider.KAKAO, UUID.randomUUID().toString(), null))
                .getId();
    }

    @Test
    void 첫기록_푸시_대기열이_차면_푸시만_생략한다() throws Exception {
        Long memberId = saveMember();
        given(memberDeviceRepository.findFcmTokensByMemberId(memberId))
                .willReturn(List.of("token-1"));
        ThreadPoolExecutor pool = firstBadgePushExecutor.getThreadPoolExecutor();
        CountDownLatch occupied = new CountDownLatch(pool.getCorePoolSize());
        CountDownLatch release = new CountDownLatch(1);
        try {
            for (int worker = 0; worker < pool.getCorePoolSize(); worker++) {
                firstBadgePushExecutor.execute(
                        () -> {
                            occupied.countDown();
                            try {
                                release.await(10, TimeUnit.SECONDS);
                            } catch (InterruptedException e) {
                                Thread.currentThread().interrupt();
                            }
                        });
            }
            assertThat(occupied.await(5, TimeUnit.SECONDS)).isTrue();
            int capacity = pool.getQueue().remainingCapacity();
            for (int task = 0; task < capacity; task++) {
                firstBadgePushExecutor.execute(() -> {});
            }
            assertThat(pool.getQueue().remainingCapacity()).isZero();

            new TransactionTemplate(transactionManager)
                    .executeWithoutResult(
                            status ->
                                    durableEvents.publish(
                                            new FirstRecordBadgeAwarded(
                                                    memberId, 42L, "첫 식사", false)));
            EventExecutorIdle.waitFor(eventExecutor);

            assertThat(
                            notificationRepository.findByMemberIdAndNotificationKey(
                                    memberId, "BADGE:42"))
                    .isPresent();
            assertThat(FirstRecordBadgePublications.idsOf(jdbc, memberId))
                    .singleElement()
                    .satisfies(
                            id ->
                                    assertThat(
                                                    jdbc.queryForObject(
                                                            "select processed_at from event_publication where id = ?",
                                                            java.sql.Timestamp.class,
                                                            id))
                                            .isNotNull());
            release.countDown();
            EventExecutorIdle.waitFor(firstBadgePushExecutor);
            verify(memberDeviceRepository, never()).findFcmTokensByMemberId(memberId);
            verify(client, never()).send(anyList(), anyMap());
        } finally {
            release.countDown();
            EventExecutorIdle.waitFor(eventExecutor);
            EventExecutorIdle.waitFor(firstBadgePushExecutor);
            FirstRecordBadgePublications.deleteFor(jdbc, memberId);
            jdbc.update("delete from member_notification where member_id = ?", memberId);
            memberRepository.deleteById(memberId);
        }
    }
}

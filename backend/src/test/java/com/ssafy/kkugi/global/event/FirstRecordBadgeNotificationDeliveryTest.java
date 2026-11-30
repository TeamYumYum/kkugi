package com.ssafy.kkugi.global.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verifyNoInteractions;

import com.ssafy.kkugi.domain.growth.application.GrowthMemberLocks;
import com.ssafy.kkugi.domain.growth.application.GrowthRecorder;
import com.ssafy.kkugi.domain.growth.event.FirstRecordBadgeAwarded;
import com.ssafy.kkugi.domain.growth.model.Badge;
import com.ssafy.kkugi.domain.growth.model.BadgeRepository;
import com.ssafy.kkugi.domain.member.application.MemberNotificationService;
import com.ssafy.kkugi.domain.member.application.MemberNotifications;
import com.ssafy.kkugi.domain.member.model.Member;
import com.ssafy.kkugi.domain.member.model.MemberNotification;
import com.ssafy.kkugi.domain.member.model.MemberNotificationRepository;
import com.ssafy.kkugi.domain.member.model.MemberRepository;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import com.ssafy.kkugi.global.event.DurableEventTestConfig.MovableClock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.TransientDataAccessResourceException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@SpringBootTest
@Import(DurableEventTestConfig.class)
@RecordApplicationEvents
class FirstRecordBadgeNotificationDeliveryTest {

    private static final String SATURATION_BADGE = "DIET_FIRST_QUEUE_TEST";
    private static final String KEY = "BADGE:42";
    private static final String TITLE = "새 뱃지를 받았어요";
    private static final String BODY = "첫 식사";
    private static final Map<String, String> DATA = Map.of("badgeId", "42");

    @Autowired private DurableEventPublisher publisher;
    @Autowired private EventPublicationRelay relay;
    @Autowired private EventPublicationRepository publications;
    @Autowired private GrowthMemberLocks growthLocks;
    @Autowired private GrowthRecorder growthRecorder;
    @Autowired private BadgeRepository badges;
    @Autowired private MemberRepository members;
    @Autowired private MemberNotificationRepository inbox;
    @Autowired private MemberNotificationService notificationService;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private ThreadPoolTaskExecutor eventExecutor;
    @Autowired private ThreadPoolTaskExecutor eventRecoveryExecutor;
    @Autowired private MovableClock clock;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ApplicationEvents applicationEvents;
    @MockitoSpyBean private MemberNotifications notifications;

    private Long memberId;

    @AfterEach
    void clean() {
        EventExecutorIdle.waitFor(eventExecutor);
        EventExecutorIdle.waitFor(eventRecoveryExecutor);
        if (memberId != null) {
            FirstRecordBadgePublications.deleteFor(jdbc, memberId);
            jdbc.update("delete from member_notification where member_id = ?", memberId);
            jdbc.update("delete from member_badge where member_id = ?", memberId);
            jdbc.update("delete from growth_member_lock where member_id = ?", memberId);
            members.deleteById(memberId);
        }
        jdbc.update("delete from badge where code = ?", SATURATION_BADGE);
        clock.reset();
    }

    @Test
    void failedSaveIsRetriedAndRedeliveryKeepsTheReadNotification() {
        prepareMember();
        doThrow(new TransientDataAccessResourceException("first inbox write failed"))
                .doCallRealMethod()
                .when(notifications)
                .recordOnce(memberId, KEY, TITLE, BODY, DATA);

        new TransactionTemplate(transactionManager)
                .executeWithoutResult(
                        transaction ->
                                publisher.publish(
                                        new FirstRecordBadgeAwarded(memberId, 42L, BODY, false)));
        EventExecutorIdle.waitFor(eventExecutor);
        Long publicationId = publicationId();

        assertThat(inbox.findByMemberIdAndNotificationKey(memberId, KEY)).isEmpty();
        assertThat(publication().getProcessedAt()).isNull();
        assertThat(publication().getAttempts()).isEqualTo(1);

        clock.advance(Duration.ofSeconds(5));
        relay.relay();
        EventExecutorIdle.waitFor(eventRecoveryExecutor);

        assertThat(publication().getProcessedAt()).isNotNull();
        assertThat(publication().getAttempts()).isEqualTo(2);
        MemberNotification saved =
                inbox.findByMemberIdAndNotificationKey(memberId, KEY).orElseThrow();
        assertThat(saved.getTitle()).isEqualTo(TITLE);
        assertThat(saved.getBody()).isEqualTo(BODY);
        assertThat(saved.getData()).isEqualTo(DATA);
        notificationService.markRead(memberId, saved.getId());
        MemberNotification read =
                inbox.findByMemberIdAndNotificationKey(memberId, KEY).orElseThrow();
        assertThat(read.getReadAt()).isNotNull();

        // 저장 후 처리됨 표시에 실패하면 같은 줄이 다시 전달된다.
        jdbc.update("update event_publication set processed_at = null where id = ?", publicationId);
        clock.advance(Duration.ofSeconds(31));
        relay.relay();
        EventExecutorIdle.waitFor(eventRecoveryExecutor);

        assertThat(publication().getAttempts()).isEqualTo(3);
        assertThat(publication().getProcessedAt()).isNotNull();
        MemberNotification replayed =
                inbox.findByMemberIdAndNotificationKey(memberId, KEY).orElseThrow();
        assertThat(replayed.getId()).isEqualTo(read.getId());
        assertThat(replayed.getSentAt()).isEqualTo(read.getSentAt());
        assertThat(replayed.getReadAt()).isEqualTo(read.getReadAt());
        assertThat(notificationService.unreadCount(memberId)).isZero();
        assertThat(applicationEvents.stream(FirstRecordBadgeAwarded.class).count()).isEqualTo(1);
    }

    @Test
    void saturatedEventExecutorCommitsAwardAndLeavesInboxForRelay() throws Exception {
        prepareMember();
        jdbc.update(
                "insert into badge (code, name, description, category, condition_kind, threshold,"
                        + " created_at, updated_at) values (?, ?, ?, 'DIET', 'FIRST_RECORD', 1,"
                        + " CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                SATURATION_BADGE,
                BODY,
                BODY);
        Long badgeId =
                jdbc.queryForObject(
                        "select id from badge where code = ?", Long.class, SATURATION_BADGE);
        Badge badge = badges.findById(badgeId).orElseThrow();
        String key = "BADGE:" + badgeId;
        assertThat(growthLocks.prepare(memberId)).isTrue();

        ThreadPoolExecutor pool = eventExecutor.getThreadPoolExecutor();
        CountDownLatch occupied = new CountDownLatch(pool.getCorePoolSize());
        CountDownLatch startAward = new CountDownLatch(1);
        CountDownLatch releaseWorkers = new CountDownLatch(1);
        FutureTask<Boolean> award =
                new FutureTask<>(
                        () -> {
                            occupied.countDown();
                            assertThat(startAward.await(10, TimeUnit.SECONDS)).isTrue();
                            return growthRecorder.award(
                                    memberId, badge, LocalDateTime.of(2026, 11, 24, 10, 0));
                        });
        try {
            eventExecutor.execute(award);
            for (int worker = 1; worker < pool.getCorePoolSize(); worker++) {
                eventExecutor.execute(
                        () -> {
                            occupied.countDown();
                            try {
                                releaseWorkers.await(10, TimeUnit.SECONDS);
                            } catch (InterruptedException e) {
                                Thread.currentThread().interrupt();
                            }
                        });
            }
            assertThat(occupied.await(5, TimeUnit.SECONDS)).isTrue();
            int capacity = pool.getQueue().remainingCapacity();
            for (int task = 0; task < capacity; task++) {
                eventExecutor.execute(() -> {});
            }
            assertThat(pool.getQueue().remainingCapacity()).isZero();
            startAward.countDown();

            assertThat(award.get(5, TimeUnit.SECONDS)).isTrue();
            assertThat(publication().getAttempts()).isEqualTo(1);
            assertThat(publication().getProcessedAt()).isNull();
            assertThat(inbox.findByMemberIdAndNotificationKey(memberId, key)).isEmpty();
            verifyNoInteractions(notifications);
        } finally {
            startAward.countDown();
            releaseWorkers.countDown();
        }
        EventExecutorIdle.waitFor(eventExecutor);

        clock.advance(Duration.ofSeconds(5));
        relay.relay();
        EventExecutorIdle.waitFor(eventRecoveryExecutor);

        assertThat(publication().getAttempts()).isEqualTo(2);
        assertThat(publication().getProcessedAt()).isNotNull();
        assertThat(inbox.findByMemberIdAndNotificationKey(memberId, key)).isPresent();
    }

    private void prepareMember() {
        clock.set(Instant.parse("2026-11-24T01:00:00Z"));
        memberId =
                members.saveAndFlush(
                                Member.register(
                                        SocialProvider.KAKAO, UUID.randomUUID().toString(), null))
                        .getId();
    }

    private Long publicationId() {
        var ids = FirstRecordBadgePublications.idsOf(jdbc, memberId);
        assertThat(ids).hasSize(1);
        return ids.getFirst();
    }

    private EventPublication publication() {
        return publications.findById(publicationId()).orElseThrow();
    }
}

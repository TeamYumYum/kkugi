package com.ssafy.kkugi.domain.growth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.growth.model.Badge;
import com.ssafy.kkugi.domain.growth.model.BadgeRepository;
import com.ssafy.kkugi.domain.growth.model.BadgeStreakKind;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.global.event.CumulativeBadgePublications;
import com.ssafy.kkugi.global.event.EventExecutorIdle;
import java.time.LocalDateTime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

// S15P31E101-616 플랜 T2~T4. 뱃지를 새로 저장할 때만, 받은 뱃지마다 한 번 발송 포트를 부른다
class GrowthBadgeNotificationTest extends GrowthIntegrationTestSupport {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 10, 21, 0);
    private static final String HANDLER = "member.first-record-badge-notification";

    @MockitoBean BadgeNotifier badgeNotifier;
    @MockitoBean MemberOnboardingStatus memberStatus;
    @Autowired GrowthRecorder recorder;
    @Autowired GrowthMemberLocks memberLocks;
    @Autowired BadgeRepository definitions;
    @Autowired JdbcTemplate jdbc;
    @Autowired PlatformTransactionManager transactionManager;
    @Autowired ThreadPoolTaskExecutor eventExecutor;

    @AfterEach
    void cleanBadgePublications() {
        EventExecutorIdle.waitFor(eventExecutor);
        jdbc.update("delete from event_publication where handler_id = ?", HANDLER);
    }

    /** 공용 시드는 스트릭 뱃지만 담는다. 첫 기록 뱃지는 이 테스트가 직접 넣는다 */
    @BeforeEach
    void seedFirstRecordBadge() {
        jdbc.update(
                "insert into badge (code, name, description, category, condition_kind, threshold,"
                        + " created_at, updated_at)"
                        + " select 'DIET_FIRST_RECORD', '첫 식사', '첫 식사를 기록했어요', 'DIET',"
                        + " 'FIRST_RECORD', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP"
                        + " where not exists (select 1 from badge where code ="
                        + " 'DIET_FIRST_RECORD')");
    }

    private Badge firstDietRecord() {
        return definitions.findAll().stream()
                .filter(b -> "DIET".equals(b.getCategory()))
                .filter(b -> "FIRST_RECORD".equals(b.getConditionKind()))
                .findFirst()
                .orElseThrow();
    }

    // T2
    @Test
    void 첫기록_지급하면_알림함_발행_기록을_남긴다() {
        Badge badge = firstDietRecord();
        assertThat(memberLocks.prepare(1L)).isTrue();

        assertThat(recorder.award(1L, badge, NOW)).isTrue();

        assertThat(memberBadgeRepository.findAllByMemberIdOrderByIdAsc(1L)).hasSize(1);
        assertThat(inboxPublications()).isEqualTo(1);
        verify(badgeNotifier, never()).notifyAwarded(anyLong(), anyLong(), anyString());
    }

    @Test
    void 첫기록_지급이_롤백되면_발행_기록도_남지_않는다() {
        Badge badge = firstDietRecord();
        assertThat(memberLocks.prepare(1L)).isTrue();

        new TransactionTemplate(transactionManager)
                .executeWithoutResult(
                        transaction -> {
                            assertThat(recorder.award(1L, badge, NOW)).isTrue();
                            assertThat(inboxPublications()).isEqualTo(1);
                            transaction.setRollbackOnly();
                        });

        assertThat(memberBadgeRepository.findAllByMemberIdOrderByIdAsc(1L)).isEmpty();
        assertThat(inboxPublications()).isZero();
    }

    // T3
    @Test
    void 탈퇴회원은_지급도_알림도_없다() {
        Badge badge = firstDietRecord();
        assertThat(memberLocks.prepare(1L)).isTrue();
        given(memberStatus.isWithdrawn(1L)).willReturn(true);

        assertThat(recorder.award(1L, badge, NOW)).isFalse();

        assertThat(inboxPublications()).isZero();
        verify(badgeNotifier, never()).notifyAwarded(anyLong(), anyLong(), anyString());
    }

    private Integer inboxPublications() {
        return jdbc.queryForObject(
                "select count(*) from event_publication where handler_id = ?",
                Integer.class,
                HANDLER);
    }

    @Test
    void PR_뱃지는_알리지_않는다() {
        jdbc.update(
                "insert into badge (code, name, description, category, condition_kind, threshold,"
                        + " created_at, updated_at)"
                        + " values ('WORKOUT_PR_FIRST_NOTIFY_TEST', '첫 PR', '첫 PR을 기록했어요',"
                        + " 'WORKOUT', 'PR_COUNT', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");
        Badge badge =
                definitions.findAll().stream()
                        .filter(b -> "WORKOUT_PR_FIRST_NOTIFY_TEST".equals(b.getCode()))
                        .findFirst()
                        .orElseThrow();
        try {
            assertThat(memberLocks.prepare(1L)).isTrue();

            assertThat(recorder.award(1L, badge, NOW)).isTrue();

            verify(badgeNotifier, never()).notifyAwarded(anyLong(), anyLong(), anyString());
        } finally {
            jdbc.update("delete from member_badge where badge_id = ?", badge.getId());
            jdbc.update("delete from badge where id = ?", badge.getId());
        }
    }

    // S15P31E101-743 T5. 누적 뱃지는 알림(616)보다 늦게 들어와 빠져 있었다. 지급하면 알린다
    // S15P31E101-804. 커밋 뒤 콜백 대신 지급과 같은 트랜잭션의 발행 기록으로 알린다
    @Test
    void 누적_뱃지를_지급하면_알림_발행_기록을_남긴다() {
        for (String[] row :
                new String[][] {
                    {"WORKOUT_VOLUME_NOTIFY_TEST", "기린 한 마리", "WORKOUT", "VOLUME_KG"},
                    {"DIET_PROTEIN_NOTIFY_TEST", "첫 닭가슴살", "DIET", "PROTEIN_G"}
                }) {
            jdbc.update(
                    "insert into badge (code, name, description, category, condition_kind, threshold,"
                            + " created_at, updated_at) values (?, ?, ?, ?, ?, 1, CURRENT_TIMESTAMP,"
                            + " CURRENT_TIMESTAMP)",
                    row[0],
                    row[1],
                    row[1],
                    row[2],
                    row[3]);
            Badge badge =
                    definitions.findAll().stream()
                            .filter(b -> row[0].equals(b.getCode()))
                            .findFirst()
                            .orElseThrow();
            try {
                assertThat(memberLocks.prepare(1L)).isTrue();

                assertThat(recorder.award(1L, badge, NOW)).isTrue();

                assertThat(CumulativeBadgePublications.idsOf(jdbc, 1L, badge.getId())).hasSize(1);
                verify(badgeNotifier, never()).notifyAwarded(anyLong(), anyLong(), anyString());
            } finally {
                EventExecutorIdle.waitFor(eventExecutor);
                CumulativeBadgePublications.deleteFor(jdbc, 1L);
                jdbc.update("delete from member_notification where member_id = ?", 1L);
                jdbc.update("delete from member_badge where badge_id = ?", badge.getId());
                jdbc.update("delete from badge where id = ?", badge.getId());
            }
        }
    }

    // T4
    @Test
    void 연속기록_단계마다_포트를_부른다() {
        Badge threeDay =
                definitions.findAll().stream()
                        .filter(b -> b.qualifiesStreak(BadgeStreakKind.DIET, 3))
                        .filter(b -> b.getThreshold() == 3)
                        .findFirst()
                        .orElseThrow();
        Badge sevenDay =
                definitions.findAll().stream()
                        .filter(b -> b.qualifiesStreak(BadgeStreakKind.DIET, 7))
                        .filter(b -> b.getThreshold() == 7)
                        .findFirst()
                        .orElseThrow();
        // 3일을 채우면 첫 단계를 받는다
        startWithDiet(1L, 1, 2, 3);
        verify(badgeNotifier, times(1)).notifyAwarded(1L, threeDay.getId(), threeDay.getName());

        // 같은 단계는 다시 받지 않으므로 더 부르지 않는다
        service.applyDailyResult(1L, d(10, 4), true);
        verify(badgeNotifier, times(1)).notifyAwarded(1L, threeDay.getId(), threeDay.getName());

        // 7일째에 다음 단계를 받으면 그 뱃지로 한 번 더 부른다
        service.applyDailyResult(1L, d(10, 5), true);
        service.applyDailyResult(1L, d(10, 6), true);
        service.applyDailyResult(1L, d(10, 7), true);
        verify(badgeNotifier, times(1)).notifyAwarded(1L, threeDay.getId(), threeDay.getName());
        verify(badgeNotifier, times(1)).notifyAwarded(1L, sevenDay.getId(), sevenDay.getName());
        assertThat(memberBadgeRepository.findAllByMemberIdOrderByIdAsc(1L)).hasSize(2);
    }
}

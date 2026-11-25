package com.ssafy.kkugi.domain.growth.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.growth.event.CumulativeBadgeAwarded;
import com.ssafy.kkugi.domain.growth.model.Badge;
import com.ssafy.kkugi.domain.growth.model.BadgeRepository;
import com.ssafy.kkugi.domain.member.event.CumulativeBadgeNotificationHandler;
import com.ssafy.kkugi.global.event.CumulativeBadgePublications;
import com.ssafy.kkugi.global.event.EventExecutorIdle;
import java.time.LocalDateTime;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * S15P31E101-804에서 찾은 누락이다. 누적 뱃지의 알림함 기록은 지급 커밋 뒤 콜백에서 남겼다. 커밋과 그 콜백 사이에 서버가 꺼지면 뱃지는 있는데 알림은 영영
 * 없었다(강제 종료 하네스 기준선에서 누적 단백질 뱃지 알림 누락으로 나타났다). 이제 알림 발행 기록을 획득 행과 같은 트랜잭션에 쓴다.
 */
@SpringBootTest
class CumulativeBadgeNoticeTest {

    private static final long MEMBER = 600_601L;
    private static final String PROTEIN = "DIET_PROTEIN_T06";

    @Autowired private GrowthRecorder recorder;
    @Autowired private CumulativeBadgeNotificationHandler handler;
    @Autowired private GrowthMemberLocks memberLocks;
    @Autowired private BadgeRepository badges;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ThreadPoolTaskExecutor eventExecutor;
    @Autowired private PlatformTransactionManager transactionManager;

    @BeforeEach
    void seed() {
        clean();
        jdbc.update(
                "insert into badge (code, name, description, category, condition_kind, threshold,"
                        + " created_at, updated_at) values (?, '단백질 시험', '단백질 시험', 'DIET',"
                        + " 'PROTEIN_G', 777, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                PROTEIN);
        jdbc.update(
                "insert into member (id, status, role, created_at, updated_at)"
                        + " values (?, 'ACTIVE', 'USER', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                MEMBER);
        memberLocks.prepare(MEMBER);
    }

    @AfterEach
    void clean() {
        EventExecutorIdle.waitFor(eventExecutor);
        CumulativeBadgePublications.deleteFor(jdbc, MEMBER);
        jdbc.update("delete from member_notification where member_id = ?", MEMBER);
        jdbc.update("delete from member_badge where member_id = ?", MEMBER);
        jdbc.update("delete from growth_member_lock where member_id = ?", MEMBER);
        jdbc.update("delete from badge where code = ?", PROTEIN);
        jdbc.update("delete from member where id = ?", MEMBER);
    }

    @Test
    void 누적_뱃지_알림_발행_기록은_획득_행과_같은_트랜잭션에_쓰인다() {
        Badge badge = protein();
        TransactionTemplate tx = new TransactionTemplate(transactionManager);

        // 지급이 롤백되면 알림 발행 기록도 남지 않는다
        tx.executeWithoutResult(
                status -> {
                    assertThat(recorder.award(MEMBER, badge, LocalDateTime.now())).isTrue();
                    // 커밋 전, 같은 트랜잭션 안에서 이미 발행 기록이 보인다. 커밋 뒤 콜백을 기다리지 않는다
                    assertThat(CumulativeBadgePublications.idsOf(jdbc, MEMBER, badge.getId()))
                            .hasSize(1);
                    status.setRollbackOnly();
                });
        assertThat(earned()).isZero();
        assertThat(CumulativeBadgePublications.idsOf(jdbc, MEMBER, badge.getId())).isEmpty();

        // 커밋되면 획득 행과 발행 기록이 함께 남고, 전달되면 알림함에 한 번 남는다
        assertThat(recorder.award(MEMBER, badge, LocalDateTime.now())).isTrue();
        EventExecutorIdle.waitFor(eventExecutor);
        assertThat(earned()).isEqualTo(1);
        assertThat(CumulativeBadgePublications.idsOf(jdbc, MEMBER, badge.getId())).hasSize(1);
        assertThat(notifications(badge)).isEqualTo(1);

        // 처리됨 표시 전에 서버가 꺼져 같은 이벤트가 다시 와도 알림은 한 번이다
        handler.on(new CumulativeBadgeAwarded(MEMBER, badge.getId(), badge.getName(), false));
        assertThat(notifications(badge)).isEqualTo(1);
    }

    private int notifications(Badge badge) {
        return jdbc.queryForObject(
                "select count(*) from member_notification where member_id = ? and notification_key = ?",
                Integer.class,
                MEMBER,
                "BADGE:" + badge.getId());
    }

    private Badge protein() {
        return badges.findAll().stream()
                .filter(badge -> PROTEIN.equals(badge.getCode()))
                .findFirst()
                .orElseThrow();
    }

    private int earned() {
        return jdbc.queryForObject(
                "select count(*) from member_badge where member_id = ?", Integer.class, MEMBER);
    }
}

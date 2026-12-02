package com.ssafy.kkugi.domain.growth.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.growth.event.FirstRecordBadgeAwarded;
import com.ssafy.kkugi.domain.growth.model.Badge;
import com.ssafy.kkugi.domain.growth.model.BadgeRepository;
import com.ssafy.kkugi.domain.member.model.ActivityLevel;
import com.ssafy.kkugi.domain.member.model.BirthDate;
import com.ssafy.kkugi.domain.member.model.BodyInfo;
import com.ssafy.kkugi.domain.member.model.Gender;
import com.ssafy.kkugi.domain.member.model.HealthGoal;
import com.ssafy.kkugi.domain.member.model.HeightCm;
import com.ssafy.kkugi.domain.member.model.Member;
import com.ssafy.kkugi.domain.member.model.MemberRepository;
import com.ssafy.kkugi.domain.member.model.MemberWeightKg;
import com.ssafy.kkugi.domain.member.model.Nickname;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import com.ssafy.kkugi.global.event.CumulativeBadgePublications;
import com.ssafy.kkugi.global.event.EventExecutorIdle;
import com.ssafy.kkugi.global.event.FirstRecordBadgePublications;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * S15P31E101-616 플랜 T5·T6과 S15P31E101-801. 뱃지 지급부터 알림함에 남기까지 실제 빈으로 본다. 테스트 설정에는 FCM 키가 없어 푸시는 나가지
 * 않지만, 알림함 저장은 발송이 꺼져 있어도 일어난다(603 D5).
 *
 * <p>지급과 알림함 저장이 실제로 커밋되도록 테스트 메서드를 트랜잭션으로 감싸지 않고 앞뒤로 행을 지운다.
 */
@Sql("/growth/badge-definitions.sql")
@SpringBootTest
@RecordApplicationEvents
class BadgeNotificationIntegrationTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 11, 10, 13, 0);

    @Autowired private GrowthRecorder recorder;
    @Autowired private GrowthMemberLocks memberLocks;
    @Autowired private BadgeRepository definitions;
    @Autowired private MemberRepository memberRepository;
    @Autowired private PlatformTransactionManager transactionManager;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ApplicationEvents events;
    @Autowired private ThreadPoolTaskExecutor eventExecutor;

    private Long memberId;

    @BeforeEach
    void setUp() {
        jdbc.update(
                "insert into badge (code, name, description, category, condition_kind, threshold,"
                        + " created_at, updated_at)"
                        + " select 'DIET_FIRST_RECORD', '첫 식사', '첫 식사를 기록했어요', 'DIET',"
                        + " 'FIRST_RECORD', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP"
                        + " where not exists (select 1 from badge where code ="
                        + " 'DIET_FIRST_RECORD')");
    }

    private void prepareMember(boolean syntheticMember) {
        memberId = saveOnboarded(syntheticMember);
        assertThat(memberLocks.prepare(memberId)).isTrue();
    }

    @AfterEach
    void clean() {
        EventExecutorIdle.waitFor(eventExecutor);
        if (memberId == null) {
            return;
        }
        FirstRecordBadgePublications.deleteFor(jdbc, memberId);
        CumulativeBadgePublications.deleteFor(jdbc, memberId);
        jdbc.update("delete from member_notification where member_id = ?", memberId);
        jdbc.update("delete from member_badge where member_id = ?", memberId);
        jdbc.update("delete from growth_member_lock where member_id = ?", memberId);
    }

    // T5
    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void 계정_유형을_판별하고_첫기록을_지급하면_알림함에_남는다(boolean syntheticMember) {
        prepareMember(syntheticMember);
        Badge badge = firstDietRecord();

        assertThat(recorder.award(memberId, badge, NOW)).isTrue();
        assertThat(events.stream(FirstRecordBadgeAwarded.class))
                .containsExactly(
                        new FirstRecordBadgeAwarded(
                                memberId, badge.getId(), badge.getName(), syntheticMember));

        EventExecutorIdle.waitFor(eventExecutor);
        assertThat(inbox()).containsExactly("BADGE:" + badge.getId() + "|BADGE|새 뱃지를 받았어요|첫 식사");
    }

    // T6
    @Test
    void 지급이_롤백되면_남지_않는다() {
        prepareMember(false);
        Badge badge = firstDietRecord();

        new TransactionTemplate(transactionManager)
                .executeWithoutResult(
                        status -> {
                            recorder.award(memberId, badge, NOW);
                            status.setRollbackOnly();
                        });

        EventExecutorIdle.waitFor(eventExecutor);
        assertThat(inbox()).isEmpty();
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from member_badge where member_id = ?",
                                Integer.class,
                                memberId))
                .isZero();
    }

    // S15P31E101-743 T8. 누적 볼륨 뱃지도 지급하면 알림함에 남는다
    @Test
    void 누적_볼륨_뱃지를_지급하면_알림함에_남는다() {
        prepareMember(false);
        jdbc.update(
                "insert into badge (code, name, description, category, condition_kind, threshold,"
                        + " created_at, updated_at) select 'WORKOUT_VOLUME_T743', '기린 한 마리',"
                        + " '누적 운동 볼륨 1,000kg을 달성했어요', 'WORKOUT', 'VOLUME_KG', 1000,"
                        + " CURRENT_TIMESTAMP, CURRENT_TIMESTAMP where not exists (select 1 from badge"
                        + " where code = 'WORKOUT_VOLUME_T743')");
        Badge badge =
                definitions.findAll().stream()
                        .filter(b -> "WORKOUT_VOLUME_T743".equals(b.getCode()))
                        .findFirst()
                        .orElseThrow();

        try {
            assertThat(recorder.award(memberId, badge, NOW)).isTrue();

            // S15P31E101-804. 알림함 저장은 지급과 함께 커밋한 발행 기록을 이벤트 실행기가 처리하며 남긴다
            EventExecutorIdle.waitFor(eventExecutor);
            assertThat(inbox())
                    .containsExactly("BADGE:" + badge.getId() + "|BADGE|새 뱃지를 받았어요|기린 한 마리");
        } finally {
            // 공유 DB에 정의 행을 남기면 뱃지 수를 세는 다른 테스트가 순서에 따라 흔들린다(리뷰 R2 F5)
            jdbc.update("delete from member_badge where badge_id = ?", badge.getId());
            jdbc.update("delete from badge where id = ?", badge.getId());
        }
    }

    private Badge firstDietRecord() {
        return definitions.findAll().stream()
                .filter(b -> "DIET".equals(b.getCategory()))
                .filter(b -> "FIRST_RECORD".equals(b.getConditionKind()))
                .findFirst()
                .orElseThrow();
    }

    private List<String> inbox() {
        return jdbc.queryForList(
                "select concat(notification_key, '|', type, '|', title, '|', body)"
                        + " from member_notification where member_id = ?",
                String.class,
                memberId);
    }

    private Long saveOnboarded(boolean syntheticMember) {
        String externalId = UUID.randomUUID().toString();
        Member member =
                syntheticMember
                        ? Member.register(
                                SocialProvider.EMAIL_DEV,
                                externalId,
                                "lt-" + externalId + "@synthetic.kkugi.test")
                        : Member.register(SocialProvider.KAKAO, externalId, null);
        member.completeOnboarding(
                Nickname.of("꾸기"),
                BodyInfo.of(
                        Gender.MALE,
                        BirthDate.of(LocalDate.of(1995, 5, 5), LocalDate.of(2026, 10, 20)),
                        HeightCm.of(new BigDecimal("175")),
                        MemberWeightKg.of(new BigDecimal("70")),
                        ActivityLevel.MODERATE),
                HealthGoal.MAINTAIN,
                LocalDateTime.of(2026, 10, 20, 9, 0));
        return memberRepository.saveAndFlush(member).getId();
    }
}

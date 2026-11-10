package com.ssafy.kkugi.domain.member.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

import com.ssafy.kkugi.domain.member.model.ActivityLevel;
import com.ssafy.kkugi.domain.member.model.BirthDate;
import com.ssafy.kkugi.domain.member.model.BodyInfo;
import com.ssafy.kkugi.domain.member.model.Gender;
import com.ssafy.kkugi.domain.member.model.HealthGoal;
import com.ssafy.kkugi.domain.member.model.HeightCm;
import com.ssafy.kkugi.domain.member.model.Member;
import com.ssafy.kkugi.domain.member.model.MemberNotification;
import com.ssafy.kkugi.domain.member.model.MemberNotificationRepository;
import com.ssafy.kkugi.domain.member.model.MemberRepository;
import com.ssafy.kkugi.domain.member.model.MemberWeightKg;
import com.ssafy.kkugi.domain.member.model.Nickname;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

// S15P31E101-603 플랜 T1~T3. 테스트 메서드에 트랜잭션을 걸지 않는다. 저장이 새 트랜잭션에서 커밋되는 실제 경로를 탄다.
// 시계를 고정해 보낸 시각과 다시 보낸 시각을 값으로 확인한다(리뷰 R1 F4, R2 F2).
@SpringBootTest
class MemberNotificationServiceTest {

    @Autowired private MemberNotifications memberNotifications;
    @Autowired private MemberNotificationService service;
    @Autowired private MemberNotificationRepository repository;
    @Autowired private MemberRepository memberRepository;
    @MockitoBean private MemberClock clock;

    private static final LocalDateTime FIRST = LocalDateTime.of(2026, 11, 10, 18, 0);
    private static final LocalDateTime READ = LocalDateTime.of(2026, 11, 10, 18, 5);
    private static final LocalDateTime SECOND = LocalDateTime.of(2026, 11, 10, 19, 0);

    @BeforeEach
    void fixClock() {
        given(clock.now()).willReturn(FIRST);
    }

    // T1
    @Test
    void 새_키는_안_읽은_알림으로_남는다() {
        Long memberId = saveOnboarded();

        memberNotifications.record(
                memberId,
                "LAST_MEAL:2026-11-10",
                "오늘의 마지막 끼니",
                "비빔밥 어때요?",
                Map.of("type", "LAST_MEAL", "date", "2026-11-10"));

        List<MemberNotification> saved = notificationsOf(memberId);
        assertThat(saved).hasSize(1);
        MemberNotification notification = saved.getFirst();
        assertThat(notification.getType()).isEqualTo("LAST_MEAL");
        assertThat(notification.getTitle()).isEqualTo("오늘의 마지막 끼니");
        assertThat(notification.getBody()).isEqualTo("비빔밥 어때요?");
        assertThat(notification.getData()).containsEntry("date", "2026-11-10");
        assertThat(notification.getSentAt()).isEqualTo(FIRST);
        assertThat(notification.isRead()).isFalse();
        assertThat(service.unreadCount(memberId)).isEqualTo(1);
    }

    // T2
    @Test
    void 같은_키는_덮어쓰고_안_읽음으로_돌린다() {
        Long memberId = saveOnboarded();
        given(clock.now()).willReturn(FIRST, READ, SECOND);
        memberNotifications.record(
                memberId, "LAST_MEAL:2026-11-10", "오늘의 마지막 끼니", "김밥 어때요?", Map.of("date", "a"));
        Long id = notificationsOf(memberId).getFirst().getId();
        service.markRead(memberId, id);
        assertThat(notificationsOf(memberId).getFirst().getReadAt()).isEqualTo(READ);

        memberNotifications.record(
                memberId, "LAST_MEAL:2026-11-10", "가벼운 저녁", "라면 어때요?", Map.of("date", "b"));

        List<MemberNotification> saved = notificationsOf(memberId);
        assertThat(saved).hasSize(1);
        assertThat(saved.getFirst().getId()).isEqualTo(id);
        assertThat(saved.getFirst().getTitle()).isEqualTo("가벼운 저녁");
        assertThat(saved.getFirst().getBody()).isEqualTo("라면 어때요?");
        assertThat(saved.getFirst().getData()).containsExactlyEntriesOf(Map.of("date", "b"));
        assertThat(saved.getFirst().getSentAt()).isEqualTo(SECOND);
        assertThat(saved.getFirst().isRead()).isFalse();
    }

    // T3
    @Test
    void 시험_알림은_남기지_않는다() {
        Long memberId = saveOnboarded();

        memberNotifications.record(memberId, "TEST", "꾸기 시험 알림", "본문", Map.of());

        assertThat(notificationsOf(memberId)).isEmpty();
    }

    @Test
    void 없는_회원의_알림은_남기지_않는다() {
        memberNotifications.record(Long.MAX_VALUE, "LAST_MEAL:2026-11-10", "제목", "본문", Map.of());

        assertThat(notificationsOf(Long.MAX_VALUE)).isEmpty();
    }

    @Test
    void 목록은_보낸_시각_최신순이다() {
        Long memberId = saveOnboarded();
        given(clock.now()).willReturn(SECOND, FIRST);
        memberNotifications.record(memberId, "WEEKLY_REPORT:2026-11-02", "리포트", "본문", Map.of());
        memberNotifications.record(memberId, "LAST_MEAL:2026-11-10", "끼니", "본문", Map.of());

        assertThat(service.list(memberId, 0, 20).getContent())
                .extracting(MemberNotification::getType)
                // 나중에 만든 행이라도 보낸 시각이 이르면 뒤에 온다
                .containsExactly("WEEKLY_REPORT", "LAST_MEAL");
    }

    private List<MemberNotification> notificationsOf(Long memberId) {
        return repository.findAll().stream()
                .filter(each -> each.getMemberId().equals(memberId))
                .toList();
    }

    private Long saveOnboarded() {
        Member member = Member.register(SocialProvider.KAKAO, UUID.randomUUID().toString(), null);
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

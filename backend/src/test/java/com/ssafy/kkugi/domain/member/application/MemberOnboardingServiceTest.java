package com.ssafy.kkugi.domain.member.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

import com.ssafy.kkugi.domain.member.event.MemberOnboarded;
import com.ssafy.kkugi.domain.member.model.ActivityLevel;
import com.ssafy.kkugi.domain.member.model.Gender;
import com.ssafy.kkugi.domain.member.model.HealthGoal;
import com.ssafy.kkugi.domain.member.model.Member;
import com.ssafy.kkugi.domain.member.model.MemberRepository;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import com.ssafy.kkugi.global.event.GrowthStartPublications;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.event.TransactionalEventListener;

// 실제 커밋으로 이벤트가 커밋 뒤에만, 성공한 온보딩에서만 전달되는지 본다(ADR-0008). 테스트 트랜잭션을 두지 않는다.
@SpringBootTest
@Import(MemberOnboardingServiceTest.Listener.class)
class MemberOnboardingServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 10, 20, 9, 0);

    @Autowired private MemberOnboardingService service;
    @Autowired private MemberRepository memberRepository;
    @Autowired private Listener listener;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private ThreadPoolTaskExecutor eventExecutor;
    @MockitoBean private MemberClock clock;

    private final List<Long> memberIds = new ArrayList<>();

    @BeforeEach
    void setUp() {
        listener.received.clear();
        given(clock.now()).willReturn(NOW);
        given(clock.today()).willReturn(NOW.toLocalDate());
    }

    @AfterEach
    void removePublications() {
        for (Long memberId : memberIds) {
            GrowthStartPublications.deleteAfterIdle(jdbc, eventExecutor, memberId);
        }
    }

    @Test
    void 온보딩이_커밋되면_이벤트가_한_번_전달된다() {
        Long memberId = registered();

        service.completeOnboarding(memberId, command("꾸기"));

        assertThat(listener.received)
                .containsExactly(new MemberOnboarded(memberId, NOW.toLocalDate()));
        assertThat(publicationsOf(memberId)).isEqualTo(1);
    }

    // S15P31E101-816 T2, D2. 자정이 온보딩 시각을 읽은 뒤에 지나든 나이 확인 뒤에 지나든 이벤트 날짜는 저장한 시각의 날짜다
    @Test
    void 이벤트_날짜는_저장한_온보딩_날짜와_같다() {
        LocalDateTime beforeMidnight = LocalDateTime.of(2026, 10, 20, 23, 59, 59);
        LocalDateTime nextDay = beforeMidnight.plusSeconds(2);

        // 온보딩 시각을 읽은 뒤 자정이 지난다
        AtomicReference<LocalDateTime> ticking = new AtomicReference<>(beforeMidnight);
        given(clock.today()).willAnswer(call -> ticking.get().toLocalDate());
        given(clock.now()).willAnswer(call -> ticking.getAndSet(nextDay));
        assertEventDateIsStoredDate(registered(), beforeMidnight);

        // 나이를 확인한 뒤 온보딩 시각을 읽기 전에 자정이 지난다
        given(clock.today()).willReturn(beforeMidnight.toLocalDate());
        given(clock.now()).willReturn(nextDay);
        assertEventDateIsStoredDate(registered(), nextDay);
    }

    private void assertEventDateIsStoredDate(Long memberId, LocalDateTime onboardedAt) {
        listener.received.clear();

        service.completeOnboarding(memberId, command("꾸기"));

        assertThat(memberRepository.findById(memberId).orElseThrow().getOnboardedAt())
                .isEqualTo(onboardedAt);
        assertThat(listener.received)
                .containsExactly(new MemberOnboarded(memberId, onboardedAt.toLocalDate()));
    }

    @Test
    void 실패한_온보딩은_이벤트를_전달하지_않는다() {
        Long memberId = registered();
        service.completeOnboarding(memberId, command("꾸기"));
        listener.received.clear();

        assertThatThrownBy(() -> service.completeOnboarding(memberId, command("다른이름")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.MEMBER_ALREADY_ONBOARDED);
        assertThat(listener.received).isEmpty();
        assertThat(publicationsOf(memberId)).isEqualTo(1);
    }

    @Test
    void 동시에_온보딩하면_하나만_성공하고_나머지는_409다() throws Exception {
        Long memberId = registered();
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService requests = Executors.newFixedThreadPool(2);
        try {
            List<Future<String>> results =
                    List.of(
                            requests.submit(() -> onboardAfter(start, memberId, "첫째")),
                            requests.submit(() -> onboardAfter(start, memberId, "둘째")));
            start.countDown();
            List<String> outcomes = new ArrayList<>();
            for (Future<String> result : results) {
                outcomes.add(result.get(30, TimeUnit.SECONDS));
            }

            assertThat(outcomes).containsExactlyInAnyOrder("OK", "MEMBER_ALREADY_ONBOARDED");
        } finally {
            requests.shutdownNow();
        }
        assertThat(memberRepository.findById(memberId).orElseThrow().isOnboarded()).isTrue();
        assertThat(listener.received)
                .containsExactly(new MemberOnboarded(memberId, NOW.toLocalDate()));
        assertThat(publicationsOf(memberId)).isEqualTo(1);
    }

    private String onboardAfter(CountDownLatch start, Long memberId, String nickname)
            throws InterruptedException {
        start.await();
        try {
            service.completeOnboarding(memberId, command(nickname));
            return "OK";
        } catch (BusinessException e) {
            return e.getErrorCode().name();
        }
    }

    @Test
    void 없는_회원은_404다() {
        assertThatThrownBy(() -> service.completeOnboarding(Long.MAX_VALUE, command("꾸기")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.NOT_FOUND);
        assertThat(listener.received).isEmpty();
        assertThat(publicationsOf(Long.MAX_VALUE)).isZero();
    }

    // S15P31E101-282 플랜 T18. 온보딩 API는 게이트 밖이라 탈퇴 회원의 남은 토큰을 서비스가 막는다
    @Test
    void 탈퇴한_회원의_온보딩은_거절() {
        Member member = Member.register(SocialProvider.KAKAO, UUID.randomUUID().toString(), null);
        member.withdraw(NOW);
        Long memberId = memberRepository.saveAndFlush(member).getId();

        assertThatThrownBy(() -> service.completeOnboarding(memberId, command("꾸기")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.MEMBER_WITHDRAWN);
        assertThat(listener.received).isEmpty();
        assertThat(publicationsOf(memberId)).isZero();
    }

    private int publicationsOf(Long memberId) {
        return GrowthStartPublications.processedAtsOf(jdbc, memberId).size();
    }

    private Long registered() {
        Long memberId =
                memberRepository
                        .saveAndFlush(
                                Member.register(
                                        SocialProvider.KAKAO, UUID.randomUUID().toString(), null))
                        .getId();
        memberIds.add(memberId);
        return memberId;
    }

    private static ProfileCommand command(String nickname) {
        return new ProfileCommand(
                nickname,
                HealthGoal.LOSE,
                Gender.FEMALE,
                LocalDate.of(1995, 5, 5),
                new BigDecimal("162.5"),
                new BigDecimal("55"),
                ActivityLevel.LIGHT);
    }

    /** 구독 컨텍스트의 핸들러처럼 커밋 뒤에 받는다. */
    @TestConfiguration
    @Component
    static class Listener {

        final List<MemberOnboarded> received = new CopyOnWriteArrayList<>();

        @TransactionalEventListener
        void on(MemberOnboarded event) {
            received.add(event);
        }
    }
}

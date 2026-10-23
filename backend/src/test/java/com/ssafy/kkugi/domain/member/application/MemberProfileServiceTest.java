package com.ssafy.kkugi.domain.member.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

import com.ssafy.kkugi.domain.member.event.MemberProfileChanged;
import com.ssafy.kkugi.domain.member.model.ActivityLevel;
import com.ssafy.kkugi.domain.member.model.Gender;
import com.ssafy.kkugi.domain.member.model.HealthGoal;
import com.ssafy.kkugi.domain.member.model.Member;
import com.ssafy.kkugi.domain.member.model.MemberRepository;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.event.TransactionalEventListener;

// 실제 커밋으로 프로필 변경 이벤트가 건강 목표나 신체 정보가 바뀐 경우에만, 커밋 뒤에 전달되는지 본다(Q-MEMBER-08, ADR-0008).
@SpringBootTest
@Import(MemberProfileServiceTest.Listener.class)
class MemberProfileServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 10, 20, 9, 0);

    @Autowired private MemberProfileService service;
    @Autowired private MemberOnboardingService onboardingService;
    @Autowired private MemberRepository memberRepository;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private Listener listener;
    @MockitoBean private MemberClock clock;

    private Long memberId;

    @BeforeEach
    void onboarded() {
        given(clock.now()).willReturn(NOW);
        given(clock.today()).willReturn(NOW.toLocalDate());
        memberId =
                memberRepository
                        .saveAndFlush(
                                Member.register(
                                        SocialProvider.KAKAO, UUID.randomUUID().toString(), null))
                        .getId();
        onboardingService.completeOnboarding(memberId, command("꾸기", HealthGoal.LOSE, "70", "175"));
        listener.received.clear();
    }

    @Test
    void 신체_정보가_바뀌면_커밋_뒤_이벤트가_한_번_전달된다() {
        service.updateProfile(memberId, command("꾸기", HealthGoal.LOSE, "68", "175"));

        assertThat(listener.received).containsExactly(new MemberProfileChanged(memberId));
    }

    @Test
    void 건강_목표가_바뀌면_이벤트가_전달된다() {
        service.updateProfile(memberId, command("꾸기", HealthGoal.GAIN, "70", "175"));

        assertThat(listener.received).containsExactly(new MemberProfileChanged(memberId));
    }

    @Test
    void 닉네임만_바뀌면_저장하고_이벤트는_없다() {
        service.updateProfile(memberId, command("새꾸기", HealthGoal.LOSE, "70", "175"));

        assertThat(memberRepository.findById(memberId).orElseThrow().getNickname().getValue())
                .isEqualTo("새꾸기");
        assertThat(listener.received).isEmpty();
    }

    @Test
    void 같은_값으로_저장하면_이벤트가_없다() {
        service.updateProfile(memberId, command("꾸기", HealthGoal.LOSE, "70.00", "175.0"));

        assertThat(listener.received).isEmpty();
    }

    @Test
    void 실패한_수정은_이벤트가_없고_프로필은_그대로다() {
        assertThatThrownBy(
                        () ->
                                service.updateProfile(
                                        memberId, command("꾸기", HealthGoal.GAIN, "70", "99")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.MEMBER_HEIGHT_OUT_OF_RANGE);

        assertThat(listener.received).isEmpty();
        assertThat(memberRepository.findById(memberId).orElseThrow().getProfile().getHealthGoal())
                .isEqualTo(HealthGoal.LOSE);
    }

    @Test
    void 겹친_수정은_나중_요청이_프로필_전체를_덮어쓴다() throws Exception {
        // 앞 요청(몸무게만 바꿈)이 회원을 읽은 뒤 기준일을 묻는 사이 뒤 요청(닉네임만 바꿈)이 시작된다.
        // 잠금이 없으면 뒤 요청이 먼저 커밋하고 앞 요청이 몸무게만 덮어써 두 요청의 값이 섞인다
        AtomicBoolean started = new AtomicBoolean();
        ExecutorService later = Executors.newSingleThreadExecutor();
        List<Future<Member>> laterResult = new CopyOnWriteArrayList<>();
        given(clock.today())
                .willAnswer(
                        invocation -> {
                            if (started.compareAndSet(false, true)) {
                                laterResult.add(
                                        later.submit(
                                                () ->
                                                        service.updateProfile(
                                                                memberId,
                                                                command(
                                                                        "새꾸기",
                                                                        HealthGoal.LOSE,
                                                                        "70",
                                                                        "175"))));
                                Thread.sleep(300);
                            }
                            return NOW.toLocalDate();
                        });
        try {
            service.updateProfile(memberId, command("꾸기", HealthGoal.LOSE, "68", "175"));
            laterResult.get(0).get(30, TimeUnit.SECONDS);
        } finally {
            later.shutdownNow();
        }

        Member member = memberRepository.findById(memberId).orElseThrow();
        assertThat(member.getNickname().getValue()).isEqualTo("새꾸기");
        assertThat(member.getProfile().getBodyInfo().getWeight().getValue())
                .isEqualByComparingTo("70");
    }

    @Test
    void 몸무게를_고쳐도_체중_기록은_생기지_않는다() {
        Integer before = weightRecords();

        service.updateProfile(memberId, command("꾸기", HealthGoal.LOSE, "68", "175"));

        assertThat(weightRecords()).isEqualTo(before);
    }

    // 플랜 S15P31E101-230 T9. 체중 기록으로 몸무게를 맞추면 바뀌고, 같은 값이 다시 와도 그대로다. 회원이 고친 것이 아니므로 프로필 변경을 알리지 않는다
    @Test
    void 체중_기록으로_몸무게를_맞추고_알리지_않는다() {
        service.syncWeight(memberId, new BigDecimal("64.5"));
        service.syncWeight(memberId, new BigDecimal("64.5"));

        Member member = memberRepository.findById(memberId).orElseThrow();
        assertThat(member.getProfile().getBodyInfo().getWeight().getValue())
                .isEqualByComparingTo("64.50");
        assertThat(member.getProfile().getBodyInfo().getHeight().getValue())
                .isEqualByComparingTo("175");
        assertThat(listener.received).isEmpty();
    }

    // 플랜 S15P31E101-230 T8. 회원이 없거나 온보딩 전이면 아무것도 바꾸지 않고 예외도 없다
    @Test
    void 프로필이_없으면_몸무게를_맞추지_않는다() {
        Long notOnboarded =
                memberRepository
                        .saveAndFlush(
                                Member.register(
                                        SocialProvider.KAKAO, UUID.randomUUID().toString(), null))
                        .getId();

        service.syncWeight(notOnboarded, new BigDecimal("64.5"));
        service.syncWeight(Long.MAX_VALUE, new BigDecimal("64.5"));

        assertThat(memberRepository.findById(notOnboarded).orElseThrow().getProfile()).isNull();
        assertThat(listener.received).isEmpty();
    }

    private Integer weightRecords() {
        return jdbcTemplate.queryForObject(
                "select count(*) from weight_record where member_id = ?", Integer.class, memberId);
    }

    private static ProfileCommand command(
            String nickname, HealthGoal healthGoal, String weightKg, String heightCm) {
        return new ProfileCommand(
                nickname,
                healthGoal,
                Gender.FEMALE,
                LocalDate.of(1995, 5, 5),
                new BigDecimal(heightCm),
                new BigDecimal(weightKg),
                ActivityLevel.LIGHT);
    }

    /** 구독 컨텍스트의 핸들러처럼 커밋 뒤에 받는다. */
    @TestConfiguration
    @Component
    static class Listener {

        final List<MemberProfileChanged> received = new CopyOnWriteArrayList<>();

        @TransactionalEventListener
        void on(MemberProfileChanged event) {
            received.add(event);
        }
    }
}

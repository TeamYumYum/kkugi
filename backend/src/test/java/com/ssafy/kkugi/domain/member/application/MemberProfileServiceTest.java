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
import com.ssafy.kkugi.domain.member.model.ProfileAvatar;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import com.ssafy.kkugi.global.event.EventExecutorIdle;
import com.ssafy.kkugi.global.event.GrowthStartPublications;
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

// 실제 커밋으로 프로필 변경 이벤트가 건강 목표나 신체 정보가 바뀐 경우에만, 커밋 뒤에 전달되는지 본다(Q-MEMBER-08, ADR-0008).
// 프로필 수정은 몸무게를 받지 않고 시작 체중을 그대로 둔다(S15P31E101-237 플랜 T1~T3).
@SpringBootTest
@Import(MemberProfileServiceTest.Listener.class)
class MemberProfileServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 10, 20, 9, 0);

    @Autowired private MemberProfileService service;
    @Autowired private ThreadPoolTaskExecutor eventExecutor;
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
        onboardingService.completeOnboarding(memberId, onboarding("70", "175"));
        EventExecutorIdle.waitFor(eventExecutor);
        listener.received.clear();
    }

    @AfterEach
    void removePublications() {
        GrowthStartPublications.deleteAfterIdle(jdbcTemplate, eventExecutor, memberId);
    }

    @Test
    void 신체_정보가_바뀌면_커밋_뒤_이벤트가_한_번_전달된다() {
        service.updateProfile(memberId, command("꾸기", HealthGoal.LOSE, "176"));

        assertThat(listener.received).containsExactly(new MemberProfileChanged(memberId));
    }

    @Test
    void 건강_목표가_바뀌면_이벤트가_전달된다() {
        service.updateProfile(memberId, command("꾸기", HealthGoal.GAIN, "175"));

        assertThat(listener.received).containsExactly(new MemberProfileChanged(memberId));
    }

    @Test
    void 닉네임만_바뀌면_저장하고_이벤트는_없다() {
        service.updateProfile(memberId, command("새꾸기", HealthGoal.LOSE, "175"));

        assertThat(memberRepository.findById(memberId).orElseThrow().getNickname().getValue())
                .isEqualTo("새꾸기");
        assertThat(listener.received).isEmpty();
    }

    // S15P31E101-336 플랜 T4
    @Test
    void 그림만_바꾸면_저장하고_이벤트는_없다() {
        service.changeAvatar(memberId, ProfileAvatar.WINK);

        assertThat(memberRepository.findById(memberId).orElseThrow().getProfile().getAvatar())
                .isEqualTo(ProfileAvatar.WINK);
        assertThat(listener.received).isEmpty();
    }

    // S15P31E101-336 플랜 T8. 프로필 수정은 그림을 받지 않으므로 고른 그림이 남는다
    @Test
    void 프로필을_고쳐도_고른_그림은_그대로다() {
        service.changeAvatar(memberId, ProfileAvatar.WINK);

        service.updateProfile(memberId, command("꾸기", HealthGoal.GAIN, "176"));

        assertThat(memberRepository.findById(memberId).orElseThrow().getProfile().getAvatar())
                .isEqualTo(ProfileAvatar.WINK);
    }

    @Test
    void 같은_값으로_저장하면_이벤트가_없다() {
        service.updateProfile(memberId, command("꾸기", HealthGoal.LOSE, "175.0"));

        assertThat(listener.received).isEmpty();
    }

    @Test
    void 실패한_수정은_이벤트가_없고_프로필은_그대로다() {
        assertThatThrownBy(
                        () -> service.updateProfile(memberId, command("꾸기", HealthGoal.GAIN, "99")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.MEMBER_HEIGHT_OUT_OF_RANGE);

        assertThat(listener.received).isEmpty();
        assertThat(memberRepository.findById(memberId).orElseThrow().getProfile().getHealthGoal())
                .isEqualTo(HealthGoal.LOSE);
    }

    @Test
    void 겹친_수정은_나중_요청이_프로필_전체를_덮어쓴다() throws Exception {
        // 앞 요청(키만 바꿈)이 회원을 읽은 뒤 기준일을 묻는 사이 뒤 요청(닉네임만 바꿈)이 시작된다.
        // 잠금이 없으면 뒤 요청이 먼저 커밋하고 앞 요청이 키만 덮어써 두 요청의 값이 섞인다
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
                                                                        "175"))));
                                Thread.sleep(300);
                            }
                            return NOW.toLocalDate();
                        });
        try {
            service.updateProfile(memberId, command("꾸기", HealthGoal.LOSE, "176"));
            laterResult.get(0).get(30, TimeUnit.SECONDS);
        } finally {
            later.shutdownNow();
        }

        Member member = memberRepository.findById(memberId).orElseThrow();
        assertThat(member.getNickname().getValue()).isEqualTo("새꾸기");
        assertThat(member.getProfile().getBodyInfo().getHeight().getValue())
                .isEqualByComparingTo("175");
    }

    // 플랜 T1. 시작 체중은 온보딩 뒤 바뀌지 않고, 프로필 수정이 체중 기록을 만들지도 않는다
    @Test
    void 프로필_수정은_몸무게를_바꾸지_않는다() {
        Integer before = weightRecords();

        service.updateProfile(memberId, command("꾸기", HealthGoal.LOSE, "180"));

        Member member = memberRepository.findById(memberId).orElseThrow();
        assertThat(member.getProfile().getBodyInfo().getWeight().getValue())
                .isEqualByComparingTo("70");
        assertThat(member.getProfile().getBodyInfo().getHeight().getValue())
                .isEqualByComparingTo("180");
        assertThat(weightRecords()).isEqualTo(before);
    }

    // 플랜 T2. 몸무게가 빠져도 활동량 같은 신체 정보가 바뀌면 프로필 변경을 알린다
    @Test
    void 몸무게_외_신체_정보가_바뀌면_프로필_변경을_알린다() {
        service.updateProfile(
                memberId,
                new ProfileUpdateCommand(
                        "꾸기",
                        HealthGoal.LOSE,
                        Gender.FEMALE,
                        LocalDate.of(1995, 5, 5),
                        new BigDecimal("175"),
                        ActivityLevel.ACTIVE));

        assertThat(listener.received).containsExactly(new MemberProfileChanged(memberId));
    }

    private Integer weightRecords() {
        return jdbcTemplate.queryForObject(
                "select count(*) from weight_record where member_id = ?", Integer.class, memberId);
    }

    private static ProfileCommand onboarding(String weightKg, String heightCm) {
        return new ProfileCommand(
                "꾸기",
                HealthGoal.LOSE,
                Gender.FEMALE,
                LocalDate.of(1995, 5, 5),
                new BigDecimal(heightCm),
                new BigDecimal(weightKg),
                ActivityLevel.LIGHT);
    }

    private static ProfileUpdateCommand command(
            String nickname, HealthGoal healthGoal, String heightCm) {
        return new ProfileUpdateCommand(
                nickname,
                healthGoal,
                Gender.FEMALE,
                LocalDate.of(1995, 5, 5),
                new BigDecimal(heightCm),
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

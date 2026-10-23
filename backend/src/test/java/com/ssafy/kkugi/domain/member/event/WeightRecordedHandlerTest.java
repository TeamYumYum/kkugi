package com.ssafy.kkugi.domain.member.event;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.ssafy.kkugi.domain.coaching.event.WeightRecorded;
import com.ssafy.kkugi.domain.member.application.MemberClock;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingService;
import com.ssafy.kkugi.domain.member.application.MemberProfileService;
import com.ssafy.kkugi.domain.member.application.ProfileCommand;
import com.ssafy.kkugi.domain.member.model.ActivityLevel;
import com.ssafy.kkugi.domain.member.model.Gender;
import com.ssafy.kkugi.domain.member.model.HealthGoal;
import com.ssafy.kkugi.domain.member.model.Member;
import com.ssafy.kkugi.domain.member.model.MemberRepository;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

// 플랜 S15P31E101-230 T5~T7, T5b. 가장 최근 날짜 기록만 프로필 몸무게에 반영하고, 반영 실패는 로그만 남긴다.
// T5b는 테스트를 트랜잭션으로 감싸지 않고 발행·커밋해 커밋 뒤 새 트랜잭션으로 실제로 저장되는지 본다(ADR-0008 AFTER_COMMIT).
@SpringBootTest
class WeightRecordedHandlerTest {

    private static final LocalDate DAY = LocalDate.of(2026, 10, 22);
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 10, 20, 9, 0);

    @Autowired private ApplicationEventPublisher eventPublisher;
    @Autowired private TransactionTemplate transactionTemplate;
    @Autowired private MemberOnboardingService onboardingService;
    @Autowired private MemberRepository memberRepository;
    @MockitoBean private MemberClock clock;

    private final MemberProfileService service = mock(MemberProfileService.class);
    private final WeightRecordedHandler handler = new WeightRecordedHandler(service);

    @Test
    void latestChangesProfileWeight() {
        handler.on(new WeightRecorded(1L, DAY, new BigDecimal("64.50"), true));

        verify(service).syncWeight(1L, new BigDecimal("64.50"));
    }

    @Test
    void notLatestKeepsProfile() {
        handler.on(new WeightRecorded(1L, DAY, new BigDecimal("70.00"), false));

        verifyNoInteractions(service);
    }

    @Test
    void failureIsLoggedOnly() {
        doThrow(new IllegalStateException("DB 오류")).when(service).syncWeight(anyLong(), any());

        assertThatCode(() -> handler.on(new WeightRecorded(1L, DAY, new BigDecimal("64.50"), true)))
                .doesNotThrowAnyException();
    }

    @Test
    void appliesAfterCommitOnly() {
        Long memberId = onboarded("70");

        transactionTemplate.executeWithoutResult(
                status -> {
                    eventPublisher.publishEvent(
                            new WeightRecorded(memberId, DAY, new BigDecimal("80.00"), true));
                    status.setRollbackOnly();
                });
        assertThat(weightOf(memberId)).isEqualByComparingTo("70");

        transactionTemplate.executeWithoutResult(
                status ->
                        eventPublisher.publishEvent(
                                new WeightRecorded(memberId, DAY, new BigDecimal("64.50"), true)));
        assertThat(weightOf(memberId)).isEqualByComparingTo("64.50");
    }

    private Long onboarded(String weightKg) {
        given(clock.now()).willReturn(NOW);
        given(clock.today()).willReturn(NOW.toLocalDate());
        Long memberId =
                memberRepository
                        .saveAndFlush(
                                Member.register(
                                        SocialProvider.KAKAO, UUID.randomUUID().toString(), null))
                        .getId();
        onboardingService.completeOnboarding(
                memberId,
                new ProfileCommand(
                        "꾸기",
                        HealthGoal.LOSE,
                        Gender.FEMALE,
                        LocalDate.of(1995, 5, 5),
                        new BigDecimal("165"),
                        new BigDecimal(weightKg),
                        ActivityLevel.LIGHT));
        return memberId;
    }

    private BigDecimal weightOf(Long memberId) {
        return memberRepository
                .findById(memberId)
                .orElseThrow()
                .getProfile()
                .getBodyInfo()
                .getWeight()
                .getValue();
    }
}

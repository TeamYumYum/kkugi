package com.ssafy.kkugi.domain.member.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.domain.member.event.MemberWithdrawn;
import com.ssafy.kkugi.domain.member.model.ActivityLevel;
import com.ssafy.kkugi.domain.member.model.BirthDate;
import com.ssafy.kkugi.domain.member.model.BodyInfo;
import com.ssafy.kkugi.domain.member.model.Gender;
import com.ssafy.kkugi.domain.member.model.HealthGoal;
import com.ssafy.kkugi.domain.member.model.HeightCm;
import com.ssafy.kkugi.domain.member.model.Member;
import com.ssafy.kkugi.domain.member.model.MemberDevice;
import com.ssafy.kkugi.domain.member.model.MemberDeviceRepository;
import com.ssafy.kkugi.domain.member.model.MemberRepository;
import com.ssafy.kkugi.domain.member.model.MemberStatus;
import com.ssafy.kkugi.domain.member.model.MemberWeightKg;
import com.ssafy.kkugi.domain.member.model.Nickname;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import com.ssafy.kkugi.global.security.AuthenticatedMember;
import com.ssafy.kkugi.global.security.MemberRole;
import com.ssafy.kkugi.global.security.jwt.AuthTokenService;
import com.ssafy.kkugi.global.security.jwt.InMemoryRefreshTokenStore;
import com.ssafy.kkugi.global.security.jwt.RefreshTokenStore;
import com.ssafy.kkugi.global.security.jwt.TokenPair;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

// S15P31E101-282 플랜 T5~T8. 테스트 메서드에 트랜잭션을 걸지 않아 탈퇴가 실제로 커밋되고, 커밋 뒤 구독자와 리프레시 토큰 삭제가 그대로 동작한다.
// 리프레시 토큰 저장소는 Redis 대신 메모리 대역을 쓴다.
@SpringBootTest
@Import(MemberWithdrawalServiceJpaTest.Config.class)
class MemberWithdrawalServiceJpaTest {

    @Autowired private MemberWithdrawalService service;
    @Autowired private MemberWithdrawer withdrawer;
    @Autowired private MemberAuthService memberAuthService;
    @Autowired private MemberRepository memberRepository;
    @Autowired private AuthTokenService authTokenService;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private WithdrawnRecorder recorder;
    @Autowired private MemberDeviceService memberDeviceService;
    @Autowired private MemberDevices memberDevices;
    @Autowired private MemberDeviceRepository memberDeviceRepository;
    @Autowired private MemberNotifications memberNotifications;

    @BeforeEach
    void clearRecorder() {
        recorder.events.clear();
    }

    @Test
    void 탈퇴하면_프로필과_소셜계정_행이_지워진다() {
        Long memberId = saveOnboarded();

        service.withdraw(memberId);

        assertThat(count("member_profile", memberId)).isZero();
        assertThat(count("social_account", memberId)).isZero();
        assertThat(memberRepository.findById(memberId))
                .get()
                .extracting(Member::getStatus)
                .isEqualTo(MemberStatus.DEACTIVATED);
    }

    @Test
    void 탈퇴가_커밋된_뒤_이벤트가_한번_전달된다() {
        Long memberId = saveOnboarded();

        service.withdraw(memberId);

        assertThat(recorder.events).containsExactly(new MemberWithdrawn(memberId));
    }

    @Test
    void 두번_탈퇴해도_이벤트는_한번() {
        Long memberId = saveOnboarded();

        service.withdraw(memberId);
        service.withdraw(memberId);

        assertThat(recorder.events).containsExactly(new MemberWithdrawn(memberId));
    }

    @Test
    void 탈퇴_뒤_리프레시_토큰으로_재발급할_수_없다() {
        Long memberId = saveOnboarded();
        TokenPair tokens =
                authTokenService.issue(new AuthenticatedMember(memberId, MemberRole.USER));

        service.withdraw(memberId);

        assertThatThrownBy(() -> authTokenService.refresh(tokens.refreshToken()))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.AUTH_REFRESH_INVALID);
    }

    // 리뷰 U5(플랜 T19). 동시에 두 번 와도 쓰기 잠금 때문에 하나만 탈퇴시키고 이벤트는 한 번이다
    @Test
    void 동시에_두번_탈퇴해도_이벤트는_한번() throws Exception {
        Long memberId = saveOnboarded();
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Boolean> first = pool.submit(() -> withdrawAfter(start, memberId));
            Future<Boolean> second = pool.submit(() -> withdrawAfter(start, memberId));
            start.countDown();

            assertThat(List.of(first.get(), second.get())).containsExactlyInAnyOrder(true, false);
        } finally {
            pool.shutdownNow();
        }
        assertThat(recorder.events).containsExactly(new MemberWithdrawn(memberId));
    }

    // 리뷰 U2(282 플랜 T20, 294 플랜 T1). 탈퇴 뒤 토큰 삭제가 실패해 리프레시 토큰이 남아도 재발급은 MEMBER_WITHDRAWN으로 거절되고
    // 남은 토큰이 지워진다
    @Test
    void 탈퇴_뒤_남은_리프레시_토큰도_거절된다() {
        Long memberId = saveOnboarded();
        TokenPair tokens =
                authTokenService.issue(new AuthenticatedMember(memberId, MemberRole.USER));
        withdrawer.withdraw(memberId);

        assertErrorCode(
                () -> memberAuthService.refresh(tokens.refreshToken()), ErrorCode.MEMBER_WITHDRAWN);
        assertErrorCode(
                () -> authTokenService.refresh(tokens.refreshToken()),
                ErrorCode.AUTH_REFRESH_INVALID);
    }

    // 294 플랜 T2. 정상 탈퇴로 리프레시 토큰이 이미 지워졌어도 쉬던 기기는 재발급에서 탈퇴 사실을 안다
    @Test
    void 정상_탈퇴_뒤_재발급은_탈퇴_코드다() {
        Long memberId = saveOnboarded();
        TokenPair tokens =
                authTokenService.issue(new AuthenticatedMember(memberId, MemberRole.USER));

        service.withdraw(memberId);

        assertErrorCode(
                () -> memberAuthService.refresh(tokens.refreshToken()), ErrorCode.MEMBER_WITHDRAWN);
    }

    // 294 플랜 T3. 리프레시 토큰 검증에 실패하면 탈퇴 회원이어도 탈퇴 사실을 알리지 않는다
    @Test
    void 탈퇴_회원이라도_리프레시_토큰이_아니면_AUTH_REFRESH_INVALID() {
        Long memberId = saveOnboarded();
        TokenPair tokens =
                authTokenService.issue(new AuthenticatedMember(memberId, MemberRole.USER));
        service.withdraw(memberId);

        assertErrorCode(
                () -> memberAuthService.refresh(tokens.accessToken()),
                ErrorCode.AUTH_REFRESH_INVALID);
    }

    // 294 플랜 T4. 탈퇴하지 않은 회원의 재발급과 회전은 그대로다
    @Test
    void 탈퇴하지_않은_회원은_재발급된다() {
        Long memberId = saveOnboarded();
        TokenPair tokens =
                authTokenService.issue(new AuthenticatedMember(memberId, MemberRole.USER));

        TokenPair renewed = memberAuthService.refresh(tokens.refreshToken());
        // 후계를 쓴 뒤의 재사용만 거절된다. 후계가 미사용이면 응답 유실로 보고 구제한다(S15P31E101-196)
        memberAuthService.refresh(renewed.refreshToken());

        assertThat(renewed.refreshToken()).isNotEqualTo(tokens.refreshToken());
        assertErrorCode(
                () -> memberAuthService.refresh(tokens.refreshToken()),
                ErrorCode.AUTH_REFRESH_INVALID);
    }

    // 294 플랜 T5. 탈퇴하지 않은 회원의 거절은 그 회원의 다른 토큰을 지우지 않는다
    @Test
    void 탈퇴하지_않은_회원의_거절은_다른_토큰을_지우지_않는다() {
        Long memberId = saveOnboarded();
        AuthenticatedMember member = new AuthenticatedMember(memberId, MemberRole.USER);
        TokenPair first = authTokenService.issue(member);
        TokenPair second = authTokenService.issue(member);
        TokenPair renewed = memberAuthService.refresh(first.refreshToken());
        // 후계를 써야 이전 토큰이 거절된다(S15P31E101-196)
        memberAuthService.refresh(renewed.refreshToken());

        assertErrorCode(
                () -> memberAuthService.refresh(first.refreshToken()),
                ErrorCode.AUTH_REFRESH_INVALID);
        assertThat(memberAuthService.refresh(second.refreshToken()).accessToken()).isNotBlank();
    }

    // S15P31E101-361 플랜 T13. 탈퇴하면 그 회원의 알림 기기만 모두 지운다
    @Test
    void 탈퇴하면_기기를_모두_지운다() {
        Long memberId = saveOnboarded();
        Long otherId = saveOnboarded();
        String prefix = UUID.randomUUID().toString().substring(0, 8);
        memberDeviceService.register(memberId, prefix + "-x", prefix + "-t1");
        memberDeviceService.register(memberId, prefix + "-y", prefix + "-t2");
        memberDeviceService.register(otherId, prefix + "-z", prefix + "-t3");

        service.withdraw(memberId);

        assertThat(count("member_device", memberId)).isZero();
        assertThat(memberDevices.tokensOf(otherId)).containsExactly(prefix + "-t3");
    }

    // S15P31E101-603 플랜 T16. 탈퇴하면 그 회원의 받은 알림만 지운다
    @Test
    void 탈퇴하면_받은_알림을_지운다() {
        Long memberId = saveOnboarded();
        Long otherId = saveOnboarded();
        memberNotifications.record(memberId, "LAST_MEAL:2026-11-09", "제목", "본문", Map.of());
        memberNotifications.record(memberId, "LAST_MEAL:2026-11-10", "제목", "본문", Map.of());
        memberNotifications.record(otherId, "LAST_MEAL:2026-11-10", "제목", "본문", Map.of());

        service.withdraw(memberId);

        assertThat(count("member_notification", memberId)).isZero();
        assertThat(count("member_notification", otherId)).isEqualTo(1);
    }

    // S15P31E101-603 D3. 탈퇴한 회원에게는 알림함 행을 만들지 않는다
    @Test
    void 탈퇴한_회원의_알림은_남기지_않는다() {
        Long memberId = saveOnboarded();
        service.withdraw(memberId);

        memberNotifications.record(memberId, "LAST_MEAL:2026-11-10", "제목", "본문", Map.of());

        assertThat(count("member_notification", memberId)).isZero();
    }

    // S15P31E101-361 플랜 T14. 이미 탈퇴한 회원을 다시 탈퇴시켜도 성공하고, 남은 기기를 지우며 이벤트는 다시 나가지 않는다
    @Test
    void 이미_탈퇴한_회원의_재호출도_기기를_지운다() {
        Long memberId = saveOnboarded();
        service.withdraw(memberId);
        // 탈퇴한 회원은 등록 API로 기기를 만들 수 없으므로(리뷰 U2) 남은 행을 저장소로 직접 넣는다
        String prefix = UUID.randomUUID().toString().substring(0, 8);
        memberDeviceRepository.saveAndFlush(
                MemberDevice.register(memberId, prefix + "-x", prefix + "-t1"));

        service.withdraw(memberId);

        assertThat(count("member_device", memberId)).isZero();
        assertThat(recorder.events).containsExactly(new MemberWithdrawn(memberId));
    }

    private static void assertErrorCode(ThrowingCallable call, ErrorCode expected) {
        assertThatThrownBy(call)
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(expected);
    }

    private boolean withdrawAfter(CountDownLatch start, Long memberId) throws InterruptedException {
        start.await();
        return withdrawer.withdraw(memberId);
    }

    private Long saveOnboarded() {
        Member member =
                Member.register(SocialProvider.KAKAO, UUID.randomUUID().toString(), "a@b.c");
        member.completeOnboarding(
                Nickname.of("꾸기"),
                BodyInfo.of(
                        Gender.MALE,
                        BirthDate.of(LocalDate.of(1995, 5, 5), LocalDate.of(2026, 10, 20)),
                        HeightCm.of(new BigDecimal("175")),
                        MemberWeightKg.of(new BigDecimal("70")),
                        ActivityLevel.MODERATE),
                HealthGoal.LOSE,
                LocalDateTime.of(2026, 10, 20, 9, 0));
        return memberRepository.saveAndFlush(member).getId();
    }

    private int count(String table, Long memberId) {
        return jdbcTemplate.queryForObject(
                "select count(*) from " + table + " where member_id = ?", Integer.class, memberId);
    }

    @TestConfiguration
    static class Config {

        @Bean
        @Primary
        RefreshTokenStore inMemoryRefreshTokenStore() {
            return new InMemoryRefreshTokenStore();
        }

        @Bean
        WithdrawnRecorder withdrawnRecorder() {
            return new WithdrawnRecorder();
        }
    }

    static class WithdrawnRecorder {

        final List<MemberWithdrawn> events = new CopyOnWriteArrayList<>();

        @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
        void on(MemberWithdrawn event) {
            events.add(event);
        }
    }
}

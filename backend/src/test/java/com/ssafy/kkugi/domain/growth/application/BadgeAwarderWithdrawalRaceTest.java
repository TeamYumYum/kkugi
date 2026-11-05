package com.ssafy.kkugi.domain.growth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.growth.model.GrowthMemberLockRepository;
import com.ssafy.kkugi.domain.growth.model.MemberBadgeRepository;
import com.ssafy.kkugi.domain.meal.application.DailyNutritionView;
import com.ssafy.kkugi.domain.meal.application.MealQueryService;
import com.ssafy.kkugi.domain.member.application.MemberOnboardingStatus;
import com.ssafy.kkugi.domain.workout.application.WorkoutRecordQueryService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

@SpringBootTest
class BadgeAwarderWithdrawalRaceTest {
    private static final Long MEMBER = 527001L;
    private static final LocalDate TODAY = LocalDate.of(2026, 11, 5);

    @Autowired private BadgeAwarder awarder;
    @Autowired private GrowthService growth;
    @Autowired private MemberBadgeRepository earned;
    @MockitoSpyBean private GrowthMemberLockRepository locks;
    @Autowired private JdbcTemplate jdbc;
    @MockitoSpyBean private MemberOnboardingStatus memberStatus;
    @MockitoBean private MealQueryService meals;
    @MockitoBean private WorkoutRecordQueryService workouts;
    @MockitoBean private GrowthToday today;
    @MockitoBean private GrowthAwardTime awardTime;

    @BeforeEach
    void prepare() {
        clean();
        jdbc.update(
                "INSERT INTO member (id, status, role, created_at, updated_at)"
                        + " VALUES (?, 'ACTIVE', 'USER', CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)",
                MEMBER);
        jdbc.update(
                "INSERT INTO badge (code, name, description, category, condition_kind, threshold,"
                        + " created_at, updated_at) VALUES ('DIET_FIRST_RECORD', 'First meal',"
                        + " 'First meal', 'DIET', 'FIRST_RECORD', 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)");
        given(today.get()).willReturn(TODAY);
        given(awardTime.now()).willReturn(TODAY.atTime(12, 0));
        given(meals.dailyNutritionTotals(MEMBER, TODAY.minusDays(365), TODAY))
                .willReturn(
                        List.of(
                                new DailyNutritionView(
                                        TODAY,
                                        1,
                                        0,
                                        BigDecimal.ZERO,
                                        BigDecimal.ZERO,
                                        BigDecimal.ZERO)));
    }

    @AfterEach
    void clean() {
        jdbc.update("DELETE FROM member_badge WHERE member_id = ?", MEMBER);
        jdbc.update("DELETE FROM growth_member_lock WHERE member_id = ?", MEMBER);
        jdbc.update("DELETE FROM member WHERE id = ?", MEMBER);
        jdbc.update(
                "DELETE FROM member_badge WHERE badge_id IN"
                        + " (SELECT id FROM badge WHERE condition_kind = 'FIRST_RECORD')");
        jdbc.update("DELETE FROM badge WHERE condition_kind = 'FIRST_RECORD'");
    }

    @Test
    void withdrawalBetweenCheckAndSaveLeavesNoBadge() throws Exception {
        var checked = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        // 잠금 행 준비 뒤 멈춰야 탈퇴 정리가 그 행까지 지운 경우를 재현할 수 있다.
        given(awardTime.now())
                .willAnswer(
                        invocation -> {
                            assertThat(memberStatus.isWithdrawn(MEMBER)).isFalse();
                            checked.countDown();
                            await(resume);
                            return TODAY.atTime(12, 0);
                        });
        try (var pool = Executors.newSingleThreadExecutor()) {
            var awarding = pool.submit(() -> awarder.awardIfEligible(MEMBER));
            try {
                assertThat(checked.await(10, TimeUnit.SECONDS)).isTrue();
                assertThat(locks.existsByMemberId(MEMBER)).isTrue();
                // 지급 스레드와 다른 연결에서 탈퇴를 커밋한 다음 Growth 정리까지 끝낸다.
                withdraw();
                growth.erase(MEMBER);
                assertThat(locks.existsByMemberId(MEMBER)).isFalse();
            } finally {
                resume.countDown();
            }
            awarding.get(10, TimeUnit.SECONDS);
        }
        assertThat(earned.findAllByMemberIdOrderByIdAsc(MEMBER)).isEmpty();
        assertThat(locks.existsByMemberId(MEMBER)).isFalse();
    }

    @Test
    void eraseWaitsForAwardThatAlreadyCheckedActiveMember() throws Exception {
        var checked = new CountDownLatch(1);
        var resume = new CountDownLatch(1);
        doAnswer(
                        invocation -> {
                            boolean withdrawn = (boolean) invocation.callRealMethod();
                            assertThat(withdrawn).isFalse();
                            checked.countDown();
                            await(resume);
                            return withdrawn;
                        })
                .when(memberStatus)
                .isWithdrawn(MEMBER);
        try (var pool = Executors.newFixedThreadPool(2)) {
            var awarding = pool.submit(() -> awarder.awardIfEligible(MEMBER));
            var erasingStarted = new CountDownLatch(1);
            try {
                assertThat(checked.await(10, TimeUnit.SECONDS)).isTrue();
                withdraw();
                var erasing =
                        pool.submit(
                                () -> {
                                    erasingStarted.countDown();
                                    growth.erase(MEMBER);
                                });
                assertThat(erasingStarted.await(10, TimeUnit.SECONDS)).isTrue();
                // 상태 확인부터 저장까지 잠금을 유지해야 탈퇴 정리가 지급을 앞지를 수 없다.
                assertThatThrownBy(() -> erasing.get(200, TimeUnit.MILLISECONDS))
                        .isInstanceOf(TimeoutException.class);
                resume.countDown();
                awarding.get(10, TimeUnit.SECONDS);
                erasing.get(10, TimeUnit.SECONDS);
            } finally {
                resume.countDown();
            }
        }
        assertThat(earned.findAllByMemberIdOrderByIdAsc(MEMBER)).isEmpty();
        assertThat(locks.existsByMemberId(MEMBER)).isFalse();
    }

    private void withdraw() {
        assertThat(
                        jdbc.update(
                                "UPDATE member SET status = 'DEACTIVATED',"
                                        + " deactivated_at = CURRENT_TIMESTAMP WHERE id = ?",
                                MEMBER))
                .isEqualTo(1);
    }

    private static void await(CountDownLatch latch) throws InterruptedException {
        assertThat(latch.await(10, TimeUnit.SECONDS)).isTrue();
    }

    /**
     * 지급 쓰기가 회원별 잠금을 실제로 지나는지 못 박는다.
     *
     * <p>T1만으로는 부족하다. T1의 중단점이 탈퇴 확인보다 앞이라, 잠금을 빼고 탈퇴만 확인하는 구조로 되돌려도 통과한다(리뷰 R1 F2 · R2 F1). 잠금을 잡지
     * 않게 바꾸면 이 단언이 깨진다.
     */
    @Test
    void awardTakesMemberLock() {
        awarder.awardIfEligible(MEMBER);

        assertThat(earned.findAllByMemberIdOrderByIdAsc(MEMBER)).hasSize(1);
        verify(locks).findForUpdateByMemberId(MEMBER);
    }
}

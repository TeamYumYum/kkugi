package com.ssafy.kkugi.invariant;

import com.ssafy.kkugi.domain.meal.application.MealCommandService;
import com.ssafy.kkugi.domain.meal.application.MealItemCommand;
import com.ssafy.kkugi.domain.meal.application.MealSaveCommand;
import com.ssafy.kkugi.domain.meal.model.MealType;
import com.ssafy.kkugi.domain.member.application.MemberDeviceService;
import com.ssafy.kkugi.domain.member.application.MemberProfileService;
import com.ssafy.kkugi.domain.member.application.MemberRegistrar;
import com.ssafy.kkugi.domain.member.application.MemberWithdrawer;
import com.ssafy.kkugi.domain.member.application.ProfileUpdateCommand;
import com.ssafy.kkugi.domain.member.application.SocialIdentity;
import com.ssafy.kkugi.domain.member.model.ActivityLevel;
import com.ssafy.kkugi.domain.member.model.Gender;
import com.ssafy.kkugi.domain.member.model.HealthGoal;
import com.ssafy.kkugi.domain.member.model.SocialProvider;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class MemberGrowthInvariantIT extends World {
    @Autowired MemberDeviceService devices;
    @Autowired MemberProfileService profiles;
    @Autowired MemberRegistrar registrar;
    @Autowired MemberWithdrawer withdrawer;
    @Autowired MealCommandService meals;

    private Action withdraw() {
        return act("탈퇴", () -> withdrawer.withdraw(A));
    }

    private Action onboard(String nickname, HealthGoal goal) {
        return act(
                "온보딩 " + nickname,
                () -> onboarding.completeOnboarding(A, profile(nickname, goal, "60")));
    }

    private Action edit(HealthGoal goal) {
        return act(
                "프로필 수정",
                () ->
                        profiles.updateProfile(
                                A,
                                new ProfileUpdateCommand(
                                        "새이름",
                                        goal,
                                        Gender.FEMALE,
                                        LocalDate.of(1996, 3, 1),
                                        new BigDecimal("160"),
                                        ActivityLevel.MODERATE)));
    }

    private Action one(String name, String handler) {
        List<Long> ids =
                jdbc.queryForList(
                        "select id from event_publication where processed_at is null and handler_id = ?",
                        Long.class,
                        handler);
        return act(name, () -> pump.deliver(ids, 1));
    }

    @Test
    void signUpTwice() {
        Action signUp =
                act(
                        "가입",
                        () ->
                                registrar.register(
                                        new SocialIdentity(SocialProvider.KAKAO, "x", null)));
        explore("가입 × 같은 소셜 계정의 가입", signUp, signUp);
    }

    @Test
    void onboardTwice() {
        member(A);
        explore("온보딩 × 온보딩", onboard("하나", HealthGoal.LOSE), onboard("둘", HealthGoal.MAINTAIN));
        explore("온보딩 × 탈퇴", onboard("하나", HealthGoal.LOSE), withdraw());
    }

    private void justOnboarded() {
        member(A);
        onboarding.completeOnboarding(A, profile("하나", HealthGoal.LOSE, "60"));
        keepPending = true;
    }

    @Test
    void planOnOnboarding() {
        justOnboarded();
        String create = "coaching.create-plan-on-member-onboarded";
        explore("첫 계획 만들기 이벤트 × 프로필 수정", one("첫 계획", create), edit(HealthGoal.MAINTAIN));
        explore("첫 계획 만들기 이벤트 × 같은 이벤트", one("첫 계획", create), one("첫 계획", create));
        explore("첫 계획 만들기 이벤트 × 탈퇴", one("첫 계획", create), withdraw());
    }

    @Test
    void otherOnboardingEvents() {
        justOnboarded();
        String growth = "growth.start-on-member-onboarded";
        String weight = "coaching.record-start-weight-on-member-onboarded";
        explore("성장 기록 시작 이벤트 × 같은 이벤트", one("성장", growth), one("성장", growth));
        explore("성장 기록 시작 이벤트 × 탈퇴", one("성장", growth), withdraw());
        explore("시작 체중 이벤트 × 같은 이벤트", one("체중", weight), one("체중", weight));
        explore("시작 체중 이벤트 × 탈퇴", one("체중", weight), withdraw());
    }

    @Test
    void streakEvents() {
        onboarded(A);
        // 사흘 치 달성 판정이 아직 성장 기록에 닿지 않았다. 3일 뱃지까지 걸린다
        jdbc.update("delete from growth_daily_judgment");
        jdbc.update(
                "update growth_record set diet_streak_days = 0, diet_longest_days = 0, diet_last_judged_on ="
                        + " null");
        jdbc.update("delete from daily_goal where goal_date < ?", today().minusDays(3));
        jdbc.update("update event_publication set processed_at = now(6)");
        jdbc.execute("drop trigger if exists inv_4");
        jdbc.update("update daily_goal set is_achieved = true, intake_kcal = target_kcal");
        Rules.TRIGGERS.stream()
                .filter(sql -> sql.startsWith("create trigger inv_4 "))
                .forEach(jdbc::execute);
        jdbc.update("delete from inv_violation");
        jdbc.update("delete from event_publication where event_type not like '%DailyGoalJudged'");
        jdbc.update(
                "delete from event_publication where json_unquote(json_extract(payload, '$.goalDate')) <"
                        + " ?",
                today().minusDays(3).toString());
        jdbc.update(
                "update event_publication set processed_at = null, payload = json_set(payload,"
                        + " '$.achieved', true)");
        keepPending = true;
        List<Long> ids = pending();
        pump(ids.get(0));
        explore(
                "스트릭 이벤트 × 같은 이벤트",
                act("판정1", () -> pump.deliver(List.of(ids.get(1)), 1)),
                act("판정1", () -> pump.deliver(List.of(ids.get(1)), 1)));
        explore(
                "스트릭 이벤트 × 다음 날의 이벤트",
                act("판정1", () -> pump.deliver(List.of(ids.get(1)), 1)),
                act("판정2", () -> pump.deliver(List.of(ids.get(2)), 1)));
        explore("스트릭 이벤트 × 탈퇴", act("판정1", () -> pump.deliver(List.of(ids.get(1)), 1)), withdraw());
    }

    private void pump(long id) {
        Thread thread = new Thread(() -> pump.deliver(List.of(id), 1), "event-seed");
        thread.start();
        try {
            thread.join();
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    void devices() {
        onboarded(A);
        onboarded(B);
        explore(
                "기기 등록 × 같은 설치의 다른 토큰",
                act("토큰1", () -> devices.register(A, "install", "t1")),
                act("토큰2", () -> devices.register(A, "install", "t2")));
        explore(
                "기기 등록 × 다른 회원의 같은 기기",
                act("회원1", () -> devices.register(A, "install", "t1")),
                act("회원2", () -> devices.register(B, "install", "t1")));
        explore("기기 등록 × 탈퇴", act("등록", () -> devices.register(A, "install", "t1")), withdraw());
    }

    @Test
    void profileAndWithdrawal() {
        onboarded(A);
        explore("프로필 수정 × 탈퇴", edit(HealthGoal.MAINTAIN), withdraw());
        explore("탈퇴 × 탈퇴", withdraw(), withdraw());
    }

    private void ate() {
        meals.save(
                new MealSaveCommand(
                        A,
                        java.util.UUID.randomUUID().toString(),
                        1,
                        java.time.OffsetDateTime.now(),
                        MealType.LUNCH,
                        List.of(MealItemCommand.unlisted("밥"))));
    }

    @Test
    void notificationAndWithdrawal() {
        onboarded(A);
        ate();
        pump(pending().get(0));
        keepPending = true;
        Action notify = one("알림함 저장", "member.first-record-badge-notification");
        explore("뱃지 알림 이벤트 × 같은 이벤트", notify, notify);
        explore("뱃지 알림 이벤트 × 탈퇴", notify, withdraw());
    }

    @Test
    void rewardReconciliation() {
        onboarded(A);
        ate();
        keepPending = true;
        Action event = one("뱃지 이벤트", "growth.badge-award-on-meal-recorded");
        Action reconcile =
                act(
                        "보상 대사",
                        () ->
                                rewards.reconcile(
                                        java.time.LocalDateTime.now(SEOUL).minusDays(2),
                                        java.time.LocalDateTime.now(SEOUL).plusDays(1)));
        explore("보상 대사 × 뱃지 이벤트", reconcile, event);
        explore("보상 대사 × 보상 대사", reconcile, reconcile);
    }
}

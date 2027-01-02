package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.*;
import com.ssafy.kkugi.domain.meal.application.MealQueryService;
import com.ssafy.kkugi.global.properties.LastMealProperties;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/** 매분 첫 생성과 재시도를 조율한다. AI 호출은 트랜잭션 밖에서 수행한다(S15P31E101-476 D2-D5). */
@Slf4j
@Service
@RequiredArgsConstructor
public class LastMealBatch {
    /** 대상 회원을 한 번에 조회하는 수. */
    static final int CHUNK_SIZE = 500;

    private final CoachingPlanRepository plans;
    private final LastMealTargetFinder targets;
    private final DailyGoalService dailyGoals;
    private final LastMealRecommendationRepository recommendations;
    private final MealQueryService meals;
    private final LastMealCalculator calculator;
    private final LastMealWriter writer;
    private final LastMealProperties properties;
    private final CoachingToday today;

    public void run() {
        LocalDateTime now = today.now().toLocalDateTime();
        LocalDate date = now.toLocalDate();
        var dueRetries = recommendations.findDueRetries(now);
        for (LastMealRecommendation r : dueRetries) {
            if (r.getRecommendationDate().isBefore(date)) {
                isolated(
                        r.getMemberId(),
                        () -> writer.abandonRetry(r.getMemberId(), r.getRecommendationDate()));
            }
        }
        if (now.toLocalTime().isBefore(properties.startTime())) return;
        createFirst(date);
        for (LastMealRecommendation r : dueRetries) {
            if (r.getRecommendationDate().equals(date)) {
                isolated(r.getMemberId(), () -> retry(r.getMemberId(), date));
            }
        }
    }

    /** 만들 수 있는 회원만 묶음 조회로 골라 첫 추천을 만든다. 한 묶음의 조회가 실패하면 그 묶음만 다음 분으로 미룬다. */
    private void createFirst(LocalDate date) {
        List<Long> memberIds = targets.membersWithoutRecommendation(date);
        for (int from = 0; from < memberIds.size(); from += CHUNK_SIZE) {
            List<Long> chunk =
                    memberIds.subList(from, Math.min(from + CHUNK_SIZE, memberIds.size()));
            List<CoachingPlan> candidates;
            try {
                candidates = targets.candidates(chunk, date);
            } catch (RuntimeException e) {
                log.error(
                        "마지막 끼니 대상 조회에 실패했다. memberId={}~{}", chunk.getFirst(), chunk.getLast(), e);
                continue;
            }
            for (CoachingPlan plan : candidates) {
                if (plan.isOpenOn(date)) isolated(plan.getMemberId(), () -> first(plan, date));
            }
        }
    }

    /** 첫 생성을 만들지 않은 이유(S15P31E101-671 D4·D7). 배치는 무시하고 다음 분에 다시 보고, 관리자 수동 실행은 409로 알린다. */
    public enum Skip {
        NOT_TODAY,
        ALREADY_EXISTS,
        NO_DAILY_GOAL,
        NO_MEAL_TODAY,
        EVENING_MEAL_EATEN,
        OVER_LIMIT
    }

    /**
     * 그 회원의 오늘 첫 추천을 만든다. 기준 시각은 보지 않는다. 배치는 기준 시각이 지난 뒤에만 부르고, 관리자 수동 실행은 시각과 관계없이 부른다
     * (S15P31E101-671 D4). 만들지 않았으면 이유를 돌려준다.
     */
    public Optional<Skip> first(CoachingPlan plan, LocalDate date) {
        if (!date.equals(today.get())) return Optional.of(Skip.NOT_TODAY);
        LocalDateTime startedAt = today.now().toLocalDateTime();
        long memberId = plan.getMemberId();
        if (recommendations.existsByMemberIdAndRecommendationDate(memberId, date))
            return Optional.of(Skip.ALREADY_EXISTS);
        Prepared prepared = prepare(plan, date);
        if (prepared.skip() != null) return Optional.of(prepared.skip());
        LastMealBasis basis = prepared.basis();
        LastMealRecommendation result;
        if (basis.isGoalMet()) result = LastMealRecommendation.goalMet(memberId, date, basis);
        else {
            LastMealCombo combo =
                    calculator.suggest(basis, plan.getCalcInput().healthGoal(), Set.of()).combo();
            result =
                    combo == null
                            ? LastMealRecommendation.firstAttemptFailed(
                                    memberId,
                                    date,
                                    basis,
                                    startedAt.plus(properties.retryInterval()))
                            : LastMealRecommendation.recommendedCombo(memberId, date, basis, combo);
        }
        try {
            writer.create(result);
        } catch (DataIntegrityViolationException e) {
            if (recommendations.findByMemberIdAndRecommendationDate(memberId, date).isEmpty())
                throw e;
            return Optional.of(Skip.ALREADY_EXISTS);
        }
        return Optional.empty();
    }

    /** 저장하지 않고 첫 생성 조건만 본다. 관리자 수동 실행이 기존 추천을 지우기 전에 부른다(S15P31E101-671 D5). */
    public Optional<Skip> check(CoachingPlan plan, LocalDate date) {
        return Optional.ofNullable(prepare(plan, date).skip());
    }

    private record Prepared(Skip skip, LastMealBasis basis) {}

    private Prepared prepare(CoachingPlan plan, LocalDate date) {
        if (!date.equals(today.get())) return new Prepared(Skip.NOT_TODAY, null);
        long memberId = plan.getMemberId();
        var goal = dailyGoals.find(memberId, date);
        if (goal.isEmpty()) return new Prepared(Skip.NO_DAILY_GOAL, null);
        var intake = meals.dailyNutritionTotals(memberId, date, date).getFirst();
        if (intake.mealCount() == 0) return new Prepared(Skip.NO_MEAL_TODAY, null);
        // 저녁을 이미 먹었으면 카드가 바로 숨겨지므로 AI를 부르지 않는다(S15P31E101-510 리뷰)
        if (meals.hasMealEatenAtOrAfter(memberId, date.atTime(properties.startTime())))
            return new Prepared(Skip.EVENING_MEAL_EATEN, null);
        LastMealBasis basis =
                calculator.basis(
                        goal.get(),
                        new MacroRatio(
                                plan.getCarbRatio(), plan.getProteinRatio(), plan.getFatRatio()),
                        intake);
        if (calculator.skipsForOverLimit(basis.getTargetKcal(), basis.getIntakeKcal()))
            return new Prepared(Skip.OVER_LIMIT, null);
        return new Prepared(null, basis);
    }

    private void retry(long memberId, LocalDate date) {
        var plan = plans.findByMemberIdAndEndedOnIsNull(memberId);
        if (plan.isEmpty()) {
            writer.abandonRetry(memberId, date);
            return;
        }
        var prepared = writer.prepareRetry(memberId, date);
        if (prepared.isEmpty()) return;
        LastMealWriter.Retry retry = prepared.get();
        writer.finishRetryCombo(
                retry,
                calculator
                        .suggest(retry.basis(), plan.get().getCalcInput().healthGoal(), Set.of())
                        .combo());
    }

    private void isolated(long memberId, Runnable action) {
        try {
            action.run();
        } catch (RuntimeException e) {
            log.error("마지막 끼니 처리에 실패했다. memberId={}", memberId, e);
        }
    }
}

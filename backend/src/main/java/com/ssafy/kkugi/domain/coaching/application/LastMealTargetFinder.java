package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import com.ssafy.kkugi.domain.coaching.model.DailyGoal;
import com.ssafy.kkugi.domain.coaching.model.DailyGoalRepository;
import com.ssafy.kkugi.domain.meal.application.MealQueryService;
import com.ssafy.kkugi.domain.meal.application.MemberDailyIntakeView;
import com.ssafy.kkugi.global.properties.LastMealProperties;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 오늘 첫 추천을 만들 수 있는 회원을 묶음 조회로 고른다. 배치가 매분 회원마다 조회하지 않게 한다. 확실히 만들 수 없는 회원만 뺀다. 최종 판정은 {@link
 * LastMealBatch#first}가 다시 한다.
 */
@Component
@RequiredArgsConstructor
class LastMealTargetFinder {

    private final CoachingPlanRepository plans;
    private final DailyGoalRepository goals;
    private final MealQueryService meals;
    private final LastMealCalculator calculator;
    private final LastMealProperties properties;

    /** 그날 열려 있는 계획이 있고 그날 추천이 없는 회원을 ID 오름차순으로 돌려준다. */
    List<Long> membersWithoutRecommendation(LocalDate date) {
        return plans.findMemberIdsWithoutLastMeal(date);
    }

    /**
     * 회원 묶음에서 첫 추천을 만들 수 있는 계획만 남긴다. 그날 식사가 없거나, 기준 시각 이후에 먹었거나, 남은 열량이 상한을 넘으면 뺀다. 하루 목표가 아직 없는
     * 회원은 식사와 관계없이 남긴다. {@link LastMealBatch#first}가 그날 목표를 만들어야 하기 때문이다.
     */
    List<CoachingPlan> candidates(List<Long> memberIds, LocalDate date) {
        LocalDateTime startAt = date.atTime(properties.startTime());
        Map<Long, BigDecimal> targets =
                goals.findByMemberIdInAndGoalDate(memberIds, date).stream()
                        .collect(
                                Collectors.toMap(DailyGoal::getMemberId, DailyGoal::getTargetKcal));
        Map<Long, MemberDailyIntakeView> intakes =
                meals.dailyIntakes(memberIds, date).stream()
                        .collect(
                                Collectors.toMap(
                                        MemberDailyIntakeView::memberId, Function.identity()));
        List<Long> remaining =
                memberIds.stream()
                        .filter(
                                id ->
                                        !targets.containsKey(id)
                                                || canRecommend(
                                                        targets.get(id), intakes.get(id), startAt))
                        .toList();
        if (remaining.isEmpty()) return List.of();
        return plans.findByMemberIdInAndEndedOnIsNullOrderByMemberId(remaining);
    }

    private boolean canRecommend(
            BigDecimal targetKcal, MemberDailyIntakeView intake, LocalDateTime startAt) {
        return intake != null
                && intake.lastEatenAt().isBefore(startAt)
                && !calculator.skipsForOverLimit(targetKcal, intake.kcal());
    }
}

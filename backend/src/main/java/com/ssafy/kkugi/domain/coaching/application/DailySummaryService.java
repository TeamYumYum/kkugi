package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.DailyGoal;
import com.ssafy.kkugi.domain.meal.application.MealQueryService;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 그날 목표·섭취·남은 칼로리(REQ-COACH-04·05). 섭취는 Meal 공개 조회로 읽고(컨텍스트 맵 Meal → Coaching), 결과는 저장하지 않는다. 식사를
 * 저장하거나 지운 뒤 다시 조회하면 바로 반영된다.
 *
 * <p>트랜잭션을 두지 않는다. 그날 하루 목표를 처음 만들 때 동시 요청과 유일 제약에 부딪히면 {@link DailyGoalService}가 새 트랜잭션으로 다시 읽는데,
 * 바깥 트랜잭션이 있으면 그 트랜잭션이 롤백 전용이 되어 다시 읽기가 실패한다.
 */
@Service
@RequiredArgsConstructor
public class DailySummaryService {

    private final DailyGoalService dailyGoalService;
    private final MealQueryService mealQueryService;
    private final CoachingToday today;

    /** 오늘보다 뒤 날짜는 INVALID_INPUT. 하루 목표가 없으면 {@code goalReady=false}이고 섭취는 그대로 보인다. */
    public DailySummary get(long memberId, LocalDate date) {
        OffsetDateTime asOf = today.now();
        Optional<DailyGoal> goal = dailyGoalService.find(memberId, date);
        int intake = mealQueryService.dailyIntakeKcal(memberId, date);
        BigDecimal target = goal.map(DailyGoal::getTargetKcal).orElse(null);
        BigDecimal remaining = target == null ? null : target.subtract(BigDecimal.valueOf(intake));
        return new DailySummary(date, goal.isPresent(), target, intake, remaining, asOf);
    }
}

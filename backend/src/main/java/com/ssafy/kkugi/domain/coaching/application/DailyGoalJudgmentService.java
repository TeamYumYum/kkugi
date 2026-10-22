package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import com.ssafy.kkugi.domain.coaching.model.DailyGoal;
import com.ssafy.kkugi.domain.meal.application.MealQueryService;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 자정 하루 목표 판정(REQ-COACH-11). 열린 계획이 있는 회원마다 판정하지 않은 날 중 최근 7일을 판정한다. 평소에는 어제 하루이고, 서버가 꺼져 있던 날은 다음
 * 실행 때 채운다. 어제까지만 보므로 하루 중 언제 돌아도 결과가 같다.
 *
 * <p>트랜잭션을 두지 않는다. 하루 목표가 없으면 {@link DailyGoalService}가 만드는데, 바깥 트랜잭션이 있으면 동시 생성 뒤 다시 읽기가 실패한다. 판정
 * 저장은 회원·날짜마다 {@link DailyGoalJudgeWriter}의 짧은 트랜잭션에서 한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DailyGoalJudgmentService {

    /** 판정하지 않은 날을 거슬러 보는 일수. 오늘−7일부터 어제까지 7일이다. */
    static final int LOOK_BACK_DAYS = 7;

    private final CoachingPlanRepository planRepository;
    private final DailyGoalService dailyGoalService;
    private final MealQueryService mealQueryService;
    private final DailyGoalJudgeWriter judgeWriter;
    private final CoachingToday today;

    public void judgeUnjudgedDays() {
        LocalDate now = today.get();
        LocalDate yesterday = now.minusDays(1);
        LocalDate lookBackFrom = now.minusDays(LOOK_BACK_DAYS);
        for (CoachingPlan plan : planRepository.findByEndedOnIsNull()) {
            LocalDate from =
                    plan.getStartedOn().isAfter(lookBackFrom) ? plan.getStartedOn() : lookBackFrom;
            for (LocalDate date = from; !date.isAfter(yesterday); date = date.plusDays(1)) {
                judgeDay(plan.getMemberId(), date);
            }
        }
    }

    /** 한 회원·날짜. 실패하면 로그만 남기고 다음으로 넘어간다. 그 날짜는 판정 전으로 남아 다음 실행 때 다시 시도한다. */
    private void judgeDay(long memberId, LocalDate date) {
        try {
            DailyGoal goal = dailyGoalService.get(memberId, date);
            if (goal.isJudged()) {
                return;
            }
            int intake = mealQueryService.dailyIntakeKcal(memberId, date);
            LocalDateTime judgedAt = today.now().toLocalDateTime();
            judgeWriter.judge(goal.getId(), intake, judgedAt);
        } catch (RuntimeException e) {
            log.error("하루 목표 판정에 실패했다. 다음 실행 때 다시 시도한다. memberId={}, date={}", memberId, date, e);
        }
    }
}

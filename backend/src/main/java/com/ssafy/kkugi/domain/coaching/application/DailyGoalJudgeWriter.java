package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.event.DailyGoalJudged;
import com.ssafy.kkugi.domain.coaching.model.DailyGoal;
import com.ssafy.kkugi.domain.coaching.model.DailyGoalRepository;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 하루 목표 하나를 판정해 저장하는 짧은 트랜잭션. 판정 결과 이벤트는 이 트랜잭션 안에서 발행하고 커밋된 뒤에 전달된다. 이미 판정된 목표면 아무것도 바꾸지 않고 이벤트도
 * 발행하지 않는다(Q-COACH-11).
 */
@Component
@RequiredArgsConstructor
public class DailyGoalJudgeWriter {

    private final DailyGoalRepository repository;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional
    public void judge(long dailyGoalId, int intakeKcal, LocalDateTime judgedAt) {
        DailyGoal goal = repository.findForJudgmentById(dailyGoalId).orElseThrow();
        if (goal.judge(intakeKcal, judgedAt)) {
            eventPublisher.publishEvent(
                    new DailyGoalJudged(
                            goal.getMemberId(), goal.getGoalDate(), goal.getAchieved()));
        }
    }
}

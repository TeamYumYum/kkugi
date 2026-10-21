package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.DailyGoal;
import com.ssafy.kkugi.domain.coaching.model.DailyGoalRepository;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 하루 목표를 쓰는 짧은 트랜잭션. 같은 날짜 동시 생성은 유일 제약으로 한쪽이 실패하고 {@link DailyGoalService}가 다시 읽는다. */
@Component
@RequiredArgsConstructor
public class DailyGoalWriter {

    private final DailyGoalRepository repository;

    @Transactional
    public DailyGoal createIfAbsent(CoachingPlan plan, LocalDate goalDate, LocalDate today) {
        return repository
                .findByMemberIdAndGoalDate(plan.getMemberId(), goalDate)
                .orElseGet(() -> repository.saveAndFlush(DailyGoal.of(plan, goalDate, today)));
    }
}

package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutGoal;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutGoalCount;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutGoalRepository;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 주간 운동 목표를 쓰는 짧은 트랜잭션. 같은 회원의 첫 설정이 동시에 두 번 오면 한쪽이 유일 제약에 걸리고, {@link WeeklyWorkoutGoalService}가 새
 * 트랜잭션으로 이 메서드를 다시 부른다. 다시 부를 때는 먼저 커밋된 행이 보여 변경으로 끝나므로 첫 주 혜택은 한 번이다.
 */
@Component
@RequiredArgsConstructor
public class WeeklyWorkoutGoalWriter {

    private final WeeklyWorkoutGoalRepository repository;

    /**
     * 처음이면 이번 주 행(1회, 첫 주)과 다음 주 행을 함께 만든다. 아니면 다음 주 행만 만들거나 고친다. 이번 주와 지난 행, 첫 주 행은 바꾸지 않는다.
     *
     * @param thisWeek 이번 주 월요일. 호출자가 한 번 계산해 다시 시도할 때도 같은 값을 넘긴다
     * @return 처음 설정이라 이번 주 행을 만들었는가
     */
    @Transactional
    public boolean apply(long memberId, LocalDate thisWeek, WeeklyWorkoutGoalCount targetCount) {
        LocalDate nextWeek = thisWeek.plusWeeks(1);
        if (!repository.existsByMemberId(memberId)) {
            repository.save(WeeklyWorkoutGoal.firstWeek(memberId, thisWeek));
            repository.saveAndFlush(WeeklyWorkoutGoal.from(memberId, nextWeek, targetCount));
            return true;
        }
        repository
                .findByMemberIdAndEffectiveWeekStartDate(memberId, nextWeek)
                .ifPresentOrElse(
                        next -> {
                            // 주가 바뀌는 순간 같은 회원의 첫 설정이 겹치면, 지난주 기준으로 다시 시도한 요청의 "다음 주"가 다른 요청이
                            // 이번 주로 만든 첫 주 행이다. 이미 시작한 주라 고치지 않는다(리뷰 R1 F6, R2 F1)
                            if (!next.isFirstWeek()) {
                                next.changeTarget(targetCount);
                            }
                        },
                        () ->
                                repository.saveAndFlush(
                                        WeeklyWorkoutGoal.from(memberId, nextWeek, targetCount)));
        return false;
    }
}

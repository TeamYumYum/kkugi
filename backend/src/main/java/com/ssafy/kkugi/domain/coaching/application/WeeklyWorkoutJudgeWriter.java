package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.event.WeeklyWorkoutGoalJudged;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutJudgment;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutJudgmentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 주간 운동 판정 하나를 저장하는 짧은 트랜잭션(S15P31E101-259 D7). 판정 행 저장과 {@link WeeklyWorkoutGoalJudged} 발행이 같은
 * 트랜잭션이므로, 이벤트는 행이 커밋될 때만 전달된다.
 *
 * <p>항상 새 트랜잭션을 연다. 즉시 판정은 Workout 저장이 커밋된 뒤의 핸들러에서 도는데, 그 시점에도 끝난 트랜잭션이 스레드에 남아 있다. 거기에 참여하면 판정 행과
 * 이벤트가 함께 사라진다({@code CoachingPlanWriter}, {@code GrowthService} 리뷰 C1과 같은 함정). 같은 주가 동시에 판정되면 유일
 * 키에 걸린 쪽이 롤백되고, 그 예외는 이 트랜잭션 밖의 {@link WeeklyWorkoutJudgmentService}가 판단한다.
 */
@Component
@RequiredArgsConstructor
public class WeeklyWorkoutJudgeWriter {

    private final WeeklyWorkoutJudgmentRepository repository;
    private final ApplicationEventPublisher eventPublisher;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void write(WeeklyWorkoutJudgment judgment) {
        repository.saveAndFlush(judgment);
        eventPublisher.publishEvent(
                new WeeklyWorkoutGoalJudged(
                        judgment.getMemberId(),
                        judgment.getWeekStartDate(),
                        judgment.isAchieved()));
    }
}

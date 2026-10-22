package com.ssafy.kkugi.domain.growth.event;

import com.ssafy.kkugi.domain.coaching.event.DailyGoalJudged;
import com.ssafy.kkugi.domain.growth.application.GrowthService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Coaching의 하루 목표 판정 결과를 식단 스트릭에 반영한다(REQ-GROWTH-06, REQ-COACH-11, ADR-0015). 판정이 커밋된 뒤에만 받는다. 같은
 * 날짜가 다시 오면 Growth가 무시한다(모델 문서 규칙 7).
 *
 * <p>반영에 실패하면 회원 ID·날짜와 함께 오류 로그를 남기고 다시 던지지 않는다. 판정은 이미 커밋되었고 Coaching은 같은 날짜를 다시 발행하지 않으므로, 그 날의
 * 스트릭 반영이 빠진 채 남는 것은 알려진 한계다(플랜 S15P31E101-167 D3). 판정 결과는 Coaching {@code daily_goal}에 남아 있어 로그의
 * 회원·날짜로 보정할 수 있다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DailyGoalJudgedHandler {

    private final GrowthService growthService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void on(DailyGoalJudged event) {
        try {
            growthService.applyDailyResult(event.memberId(), event.goalDate(), event.achieved());
        } catch (RuntimeException e) {
            log.error(
                    "하루 판정 결과를 스트릭에 반영하지 못했다. memberId={}, goalDate={}, achieved={}",
                    event.memberId(),
                    event.goalDate(),
                    event.achieved(),
                    e);
        }
    }
}

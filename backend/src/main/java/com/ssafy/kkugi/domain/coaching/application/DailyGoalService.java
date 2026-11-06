package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.DailyGoal;
import com.ssafy.kkugi.domain.coaching.model.DailyGoalRepository;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.time.LocalDate;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * 날짜별 하루 목표(REQ-COACH-03). 그날을 처음 조회할 때 열린 계획 값으로 만든다. 지난 날짜는 바꾸지 않고, 다시 계산한 날의 판정 전 목표만 새 값으로
 * 바뀐다(Q-COACH-03, {@link PlanAdjustmentWriter#applyRecalc}).
 */
@Service
@RequiredArgsConstructor
public class DailyGoalService {

    private final DailyGoalWriter writer;
    private final DailyGoalRepository repository;
    private final CoachingPlanService planService;
    private final CoachingToday today;

    /**
     * 오늘보다 뒤 날짜는 {@link ErrorCode#INVALID_INPUT}({@link DailyGoal#checkGoalDate}). 계획이 없거나 그 날짜에 열려
     * 있지 않으면 {@link ErrorCode#NOT_FOUND}이고, 폰은 "목표 준비 중"으로 보인다(REQ-HOME-03).
     */
    public DailyGoal get(long memberId, LocalDate goalDate) {
        return find(memberId, goalDate)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    /**
     * {@link #get}과 같지만 계획이 없거나 그 날짜에 열려 있지 않으면 비어 있다. 오늘 요약처럼 "목표 준비 중"을 오류가 아닌 값으로 다루는 쪽이 쓴다.
     * 오늘보다 뒤 날짜는 여기서도 {@link ErrorCode#INVALID_INPUT}이다.
     */
    public Optional<DailyGoal> find(long memberId, LocalDate goalDate) {
        LocalDate now = today.get();
        DailyGoal.checkGoalDate(goalDate, now);
        Optional<DailyGoal> existing = repository.findByMemberIdAndGoalDate(memberId, goalDate);
        if (existing.isPresent()) {
            return existing;
        }
        return planService
                .ensurePlan(memberId)
                .filter(plan -> plan.isOpenOn(goalDate))
                .map(plan -> create(plan, goalDate, now));
    }

    private DailyGoal create(CoachingPlan plan, LocalDate goalDate, LocalDate today) {
        try {
            return writer.createIfAbsent(plan, goalDate, today);
        } catch (DataIntegrityViolationException e) {
            // 같은 날짜를 동시에 열면 한쪽이 유일 제약에 걸린다. 먼저 커밋된 하루 목표를 쓴다(모델 문서 2.2)
            return repository
                    .findByMemberIdAndGoalDate(plan.getMemberId(), goalDate)
                    .orElseThrow(() -> e);
        }
    }
}

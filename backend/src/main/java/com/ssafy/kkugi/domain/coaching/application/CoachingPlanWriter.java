package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.AdjustmentBasis;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import com.ssafy.kkugi.domain.coaching.model.DailyGoal;
import com.ssafy.kkugi.domain.coaching.model.DailyGoalRepository;
import com.ssafy.kkugi.domain.coaching.model.PlanInput;
import com.ssafy.kkugi.domain.coaching.model.PlanSource;
import com.ssafy.kkugi.domain.coaching.model.TargetCalculator;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 코칭 계획을 쓰는 한 번짜리 트랜잭션. 온보딩 이벤트는 온보딩 트랜잭션이 커밋된 뒤에 오는데, 그 시점에도 끝난 트랜잭션이 스레드에 남아 있어 참여하면 저장되지 않는다.
 * 그래서 항상 새 트랜잭션을 연다. 같은 이유로 바깥 트랜잭션 안에서 불려도 유일 제약 위반 뒤 다시 읽기가 동작한다.
 */
@Component
@RequiredArgsConstructor
public class CoachingPlanWriter {

    private static final TargetCalculator CALCULATOR = new TargetCalculator();

    private final CoachingPlanRepository repository;
    private final DailyGoalRepository dailyGoalRepository;
    private final PlanLocks locks;

    /** 열린 계획이 있으면 그대로 두고, 없으면 기본 공식으로 만든다(온보딩 중복 수신 무시, 모델 문서 1.1). */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public CoachingPlan createIfAbsent(long memberId, PlanInput input, LocalDate today) {
        return repository
                .findByMemberIdAndEndedOnIsNull(memberId)
                .orElseGet(
                        () ->
                                repository.saveAndFlush(
                                        CoachingPlan.byFormula(
                                                memberId, input, CALCULATOR, today)));
    }

    /** 열린 계획에 재계산 대기를 켠다. 열린 계획이 없으면 아무것도 하지 않는다(플랜 S15P31E101-313 D2). */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void requestRecalc(long memberId, LocalDateTime requestedAt) {
        repository.findOpenForUpdate(memberId).ifPresent(plan -> plan.requestRecalc(requestedAt));
    }

    /** 열린 계획의 재계산 대기를 끈다. 계획과 하루 목표는 그대로다(D5). */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void clearRecalcRequest(long memberId) {
        repository.findOpenForUpdate(memberId).ifPresent(CoachingPlan::clearRecalcRequest);
    }

    /**
     * 회원이 직접 고친 목표로 새 버전을 연다(REQ-COACH-14, S15P31E101-499 D5). 범위는 잠근 열린 버전의 추천값으로 검사한다. 오늘 하루 목표가
     * 없으면 옛 값으로 먼저 만들고, 있으면 그대로 둔다. 그래서 새 값은 내일 하루 목표부터 적용된다(구현 기준 4.3). 열린 계획이 없으면(탈퇴로 지워진 경우) 비어
     * 있다.
     *
     * <p>잠금 순서는 오늘 하루 목표, 계획이다. 주간 재조정의 쓰기({@link PlanAdjustmentWriter})와 탈퇴 삭제의 순서와 같아 기다림이 순환하지
     * 않는다. 닫기를 먼저 DB에 반영해야 새 버전이 열린 버전 유일 키에 걸리지 않는다. Hibernate는 flush 때 INSERT를 UPDATE보다 먼저 보내기
     * 때문이다.
     *
     * @throws BusinessException {@link ErrorCode#COACHING_TARGET_OUT_OF_RANGE} 범위 밖
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public Optional<CoachingPlan> setManualTarget(long memberId, int targetKcal, LocalDate today) {
        PlanLocks.Locked rows = locks.lock(memberId, today, PlanLocks.Path.MANUAL);
        Optional<DailyGoal> todayGoal = rows.todayGoal();
        Optional<CoachingPlan> locked = rows.plan();
        if (locked.isEmpty()) {
            return Optional.empty();
        }
        CoachingPlan open = locked.get();
        if (!open.manualRange().contains(targetKcal)) {
            throw new BusinessException(ErrorCode.COACHING_TARGET_OUT_OF_RANGE);
        }
        BigDecimal target = BigDecimal.valueOf(targetKcal).setScale(1);
        if (open.getSource() == PlanSource.MANUAL && open.getTargetKcal().compareTo(target) == 0) {
            // 같은 값을 다시 보내면(두 번 누름 등) 새 버전을 만들지 않는다(리뷰)
            return Optional.of(open);
        }
        // 오늘 하루 목표는 부르는 쪽이 잠그기 전에 옛 값으로 만들어 둔다. 여기서 없는 행에 넣으면 갭 락끼리 교착한다(리뷰). 그 사이 끼어든 쓰기로 아직 없다면
        // 오늘 목표는 처음 조회할 때 새 값으로 만들어진다. 드문 경쟁이라 받아들인다
        open.close(today);
        repository.flush();
        return Optional.of(
                repository.saveAndFlush(
                        CoachingPlan.manual(
                                open,
                                target,
                                CALCULATOR.ratioFor(open.getCalcInput(), target),
                                basisOf(open, today),
                                today)));
    }

    /**
     * 새 직접 수정 버전의 근거. 근거가 없는 옛 버전은 추천값(그 버전의 목표)만 담은 근거를 만든다. 비워 두면 다음 수정부터 회원 값이 추천값이 되어 범위가 계속
     * 넓어진다(리뷰).
     */
    private static AdjustmentBasis basisOf(CoachingPlan open, LocalDate today) {
        if (open.getBasis() != null) {
            return open.getBasis();
        }
        double tdee =
                open.getEstimate() != null
                        ? open.getEstimate().tdeeKcal()
                        : CALCULATOR.calculate(open.getCalcInput(), today).estimate().tdeeKcal();
        return AdjustmentBasis.initial(tdee, open.recommendedKcal(), false);
    }
}

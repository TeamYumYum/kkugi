package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import com.ssafy.kkugi.domain.coaching.model.PlanInput;
import com.ssafy.kkugi.domain.coaching.model.TargetCalculator;
import java.time.LocalDate;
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
}

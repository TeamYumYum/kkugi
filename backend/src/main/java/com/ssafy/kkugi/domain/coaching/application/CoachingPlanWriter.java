package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import com.ssafy.kkugi.domain.coaching.model.DailyGoal;
import com.ssafy.kkugi.domain.coaching.model.DailyGoalRepository;
import com.ssafy.kkugi.domain.coaching.model.PlanInput;
import com.ssafy.kkugi.domain.coaching.model.TargetCalculator;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.function.Supplier;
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
     * 열린 버전을 오늘로 닫고 {@code input}이 주는 값으로 오늘 시작하는 새 버전을 연다. 오늘 하루 목표가 판정 전이면 새 값으로 바꾼다(D3·D4). 열린
     * 계획이 없거나 입력이 비면(탈퇴로 지워진 경우) 아무것도 하지 않는다.
     *
     * <p>입력(프로필, 최신 체중)은 잠근 뒤에 읽는다. 먼저 읽으면, 읽은 뒤에 커밋된 프로필 수정이 켠 대기를 이 닫기가 지우고 옛 프로필로 새 버전을 열어 바뀐
     * 프로필이 사라진다. 잠근 뒤에 읽으면 그 수정은 이미 보이거나, 대기 켜기가 이 커밋을 기다렸다가 새 버전에 대기를 켠다.
     *
     * <p>잠금 순서는 오늘 하루 목표, 계획이다. 탈퇴 삭제({@link CoachingMemberEraser})의 순서와 같아 기다림이 순환하지 않는다. 닫기를 먼저
     * DB에 반영해야 새 버전이 열린 버전 유일 키에 걸리지 않는다. Hibernate는 flush 때 INSERT를 UPDATE보다 먼저 보내기 때문이다.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void replace(long memberId, Supplier<Optional<PlanInput>> input, LocalDate today) {
        Optional<DailyGoal> todayGoal = dailyGoalRepository.findForUpdate(memberId, today);
        Optional<CoachingPlan> open = repository.findOpenForUpdate(memberId);
        if (open.isEmpty()) {
            return;
        }
        Optional<PlanInput> nextInput = input.get();
        if (nextInput.isEmpty()) {
            return;
        }
        open.get().close(today);
        repository.flush();
        CoachingPlan next =
                repository.saveAndFlush(
                        CoachingPlan.byFormula(memberId, nextInput.get(), CALCULATOR, today));
        todayGoal.ifPresent(goal -> goal.retarget(next));
    }
}

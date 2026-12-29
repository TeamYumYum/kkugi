package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import com.ssafy.kkugi.domain.member.application.MemberProfileQueryService;
import com.ssafy.kkugi.domain.member.application.MemberProfileSnapshot;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * 코칭 계획(REQ-COACH-01·02·14·17). 계산 입력은 {@link PlanInputSource}가 지금 프로필과 최신 체중으로 만든다. 프로필이 바뀌면 재계산
 * 대기를 켜고, 회원의 선택에 따라 다시 계산하거나 대기만 끈다. 회원은 목표를 직접 고칠 수도 있다.
 *
 * <p>트랜잭션을 두지 않는다. 쓰기는 {@link CoachingPlanWriter}와 {@link PlanAdjustmentService}가 새 트랜잭션으로 하고, 유일
 * 제약 위반 뒤 다시 읽기는 여기서 한다.
 */
@Service
@RequiredArgsConstructor
public class CoachingPlanService {

    private final CoachingPlanWriter writer;
    private final CoachingPlanRepository repository;
    private final MemberProfileQueryService memberProfiles;
    private final PlanInputSource inputs;
    private final PlanAdjustmentService adjustments;
    private final DailyGoalWriter dailyGoals;
    private final CoachingToday today;

    /**
     * 회원의 열린 계획. 없고 온보딩을 마친 회원이면 지금 프로필로 만든다. 온보딩 이벤트 처리와 하루 목표 조회가 함께 쓰므로, 이벤트 처리가 실패해도 첫 조회에서 계획이
     * 생긴다(플랜 D3·D4). 온보딩 전이거나 없는 회원이면 비어 있다.
     */
    public Optional<CoachingPlan> ensurePlan(long memberId) {
        Optional<CoachingPlan> open = repository.findByMemberIdAndEndedOnIsNull(memberId);
        if (open.isPresent()) {
            return open;
        }
        return memberProfiles.findProfile(memberId).map(profile -> create(memberId, profile));
    }

    private CoachingPlan create(long memberId, MemberProfileSnapshot profile) {
        try {
            return writer.createIfAbsent(
                    memberId, profile, inputs.of(memberId, profile), today.now().toLocalDateTime());
        } catch (DataIntegrityViolationException e) {
            // 같은 회원의 계획을 동시에 만들면 열린 버전 유일 제약에 한쪽이 걸린다. 먼저 커밋된 계획을 쓴다
            return repository.findByMemberIdAndEndedOnIsNull(memberId).orElseThrow(() -> e);
        }
    }

    /**
     * 프로필이 바뀐 회원의 열린 계획에 재계산 대기를 켠다. 계획이 없으면 처음 조회할 때 새 프로필로 만들어지므로 그대로 둔다. 그때 옛 프로필로 계획을 만들던 중이면
     * 만드는 쪽이 저장 뒤 프로필을 다시 읽어 대기를 켠다({@link CoachingPlanWriter#createIfAbsent}).
     */
    public void requestRecalc(long memberId) {
        writer.requestRecalc(memberId, today.now().toLocalDateTime());
    }

    /**
     * 회원이 안내에서 고른 결과를 반영한다(REQ-COACH-17). {@code recalculate}면 대기와 관계없이 주간 재조정과 같은 세 단계로 다시
     * 계산한다(S15P31E101-499 D1·D2). 아니면 대기만 끈다. 열린 계획이 없으면 지금 프로필로 만들고 끝낸다(방금 만든 계획을 닫지 않는다).
     *
     * @throws BusinessException {@link ErrorCode#COACHING_RECALC_UNAVAILABLE} 계산 서버 실패, {@link
     *     ErrorCode#CONFLICT} 계산하는 사이 계획이 바뀜
     */
    public void choose(long memberId, boolean recalculate) {
        if (!recalculate) {
            writer.clearRecalcRequest(memberId);
            return;
        }
        if (repository.findByMemberIdAndEndedOnIsNull(memberId).isEmpty()) {
            ensurePlan(memberId);
            return;
        }
        adjustments.recalculate(memberId);
    }

    /**
     * 회원이 목표를 직접 고친다(REQ-COACH-14, S15P31E101-499 D5). 계산 서버를 부르지 않는다. 새 값은 내일 하루 목표부터 적용된다.
     *
     * @return 새로 연 직접 수정 버전
     * @throws BusinessException {@link ErrorCode#COACHING_TARGET_OUT_OF_RANGE} 추천값 ±20% 밖이거나 성별 하한
     *     미만
     */
    public CoachingPlan changeTarget(long memberId, int targetKcal) {
        CoachingPlan plan = current(memberId);
        // 오늘 하루 목표를 잠그기 전에 옛 값으로 만든다. 잠근 뒤 없는 행에 넣으면 같은 갭을 잠근 다른 쓰기와 교착한다(리뷰)
        try {
            dailyGoals.createIfAbsent(plan, today.get(), today.get());
        } catch (DataIntegrityViolationException e) {
            // 같은 날 목표를 다른 요청이 먼저 만들었다. 그 행을 쓴다
        }
        return writer.setManualTarget(memberId, targetKcal, today.get())
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    /**
     * 회원의 지금 계획. 없으면 지금 프로필로 만든다({@link #ensurePlan}). 온보딩 게이트를 지난 회원이면 프로필이 있으므로 비지 않는다. 그래도 없으면
     * {@link ErrorCode#NOT_FOUND}다. 재계산 대기 여부를 담아 홈이 안내를 띄운다(REQ-COACH-17).
     */
    public CoachingPlan current(long memberId) {
        return ensurePlan(memberId).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }
}

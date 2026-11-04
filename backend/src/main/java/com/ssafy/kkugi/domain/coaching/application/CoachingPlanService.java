package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.ActivityLevel;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import com.ssafy.kkugi.domain.coaching.model.Gender;
import com.ssafy.kkugi.domain.coaching.model.HealthGoal;
import com.ssafy.kkugi.domain.coaching.model.PlanInput;
import com.ssafy.kkugi.domain.member.application.MemberProfileQueryService;
import com.ssafy.kkugi.domain.member.application.MemberProfileSnapshot;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * 코칭 계획(REQ-COACH-01·02). 프로필은 Member 공개 조회로 읽어 시점 값으로 보관한다(모델 문서 5장). 몸무게는 프로필의 시작 체중이 아니라
 * Coaching의 현재 몸무게를 쓴다(S15P31E101-230). 프로필이 바뀌면 재계산 대기를 켜고, 회원의 선택에 따라 새 버전을 열거나 대기만
 * 끈다(REQ-COACH-17).
 *
 * <p>트랜잭션을 두지 않는다. 쓰기는 {@link CoachingPlanWriter}가 새 트랜잭션으로 하고, 유일 제약 위반 뒤 다시 읽기는 여기서 한다.
 */
@Service
@RequiredArgsConstructor
public class CoachingPlanService {

    private final CoachingPlanWriter writer;
    private final CoachingPlanRepository repository;
    private final MemberProfileQueryService memberProfiles;
    private final LatestWeightService latestWeights;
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
            return writer.createIfAbsent(memberId, toInput(memberId, profile), today.get());
        } catch (DataIntegrityViolationException e) {
            // 같은 회원의 계획을 동시에 만들면 열린 버전 유일 제약에 한쪽이 걸린다. 먼저 커밋된 계획을 쓴다
            return repository.findByMemberIdAndEndedOnIsNull(memberId).orElseThrow(() -> e);
        }
    }

    /** 지금 프로필과 최신 체중으로 만든 계산 입력(S15P31E101-498). 주간 재조정이 쓴다. 탈퇴 등으로 프로필이 없으면 비어 있다. */
    public Optional<PlanInput> currentInput(long memberId) {
        return memberProfiles.findProfile(memberId).map(p -> toInput(memberId, p));
    }

    /**
     * Member는 enum을 이름 문자열로 내보낸다. 값 이름은 ERD 2장과 같아 Coaching enum으로 그대로 바꾼다. 몸무게는 가장 최근 체중 기록이고, 기록이
     * 없으면 프로필의 시작 체중이다.
     */
    private PlanInput toInput(long memberId, MemberProfileSnapshot profile) {
        return new PlanInput(
                Gender.valueOf(profile.gender()),
                profile.birthDate(),
                profile.heightCm(),
                latestWeights.resolve(memberId, profile.startWeightKg()).weightKg(),
                HealthGoal.valueOf(profile.healthGoal()),
                ActivityLevel.valueOf(profile.activityLevel()));
    }

    /** 프로필이 바뀐 회원의 열린 계획에 재계산 대기를 켠다. 계획이 없으면 처음 조회할 때 새 프로필로 만들어지므로 그대로 둔다. */
    public void requestRecalc(long memberId) {
        writer.requestRecalc(memberId, today.now().toLocalDateTime());
    }

    /**
     * 회원이 안내에서 고른 결과를 반영한다(REQ-COACH-17). {@code recalculate}면 대기와 관계없이 지금 프로필과 최신 체중으로 새 버전을 연다(모델
     * 문서 1.1). 아니면 대기만 끈다. 열린 계획이 없으면 지금 프로필로 만들고 끝낸다(방금 만든 계획을 닫지 않는다, 플랜 D3).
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
        // 프로필과 최신 체중은 계획을 잠근 뒤에 읽는다(CoachingPlanWriter#replace)
        writer.replace(
                memberId,
                () -> memberProfiles.findProfile(memberId).map(p -> toInput(memberId, p)),
                today.get());
    }

    /**
     * 회원의 지금 계획. 없으면 지금 프로필로 만든다({@link #ensurePlan}). 온보딩 게이트를 지난 회원이면 프로필이 있으므로 비지 않는다. 그래도 없으면
     * {@link ErrorCode#NOT_FOUND}다. 재계산 대기 여부를 담아 홈이 안내를 띄운다(REQ-COACH-17).
     */
    public CoachingPlan current(long memberId) {
        return ensurePlan(memberId).orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }
}

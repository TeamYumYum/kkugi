package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.ActivityLevel;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import com.ssafy.kkugi.domain.coaching.model.Gender;
import com.ssafy.kkugi.domain.coaching.model.HealthGoal;
import com.ssafy.kkugi.domain.coaching.model.PlanInput;
import com.ssafy.kkugi.domain.member.application.MemberProfileQueryService;
import com.ssafy.kkugi.domain.member.application.MemberProfileSnapshot;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * 코칭 계획(REQ-COACH-01·02). 프로필은 Member 공개 조회로 읽어 시점 값으로 보관한다(모델 문서 5장). 몸무게는 프로필의 시작 체중이 아니라
 * Coaching의 현재 몸무게를 쓴다(S15P31E101-230).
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
}

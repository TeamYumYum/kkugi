package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import com.ssafy.kkugi.domain.coaching.model.DailyGoalRepository;
import com.ssafy.kkugi.domain.coaching.model.LastMealRecommendationRepository;
import com.ssafy.kkugi.domain.coaching.model.PlanAdjustmentRepository;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportRepository;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutGoalRepository;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutJudgmentRepository;
import com.ssafy.kkugi.domain.coaching.model.WeightRecordRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 탈퇴한 회원의 Coaching 데이터를 지운다(REQ-MEMBER-10, Q-NF-04, 플랜 S15P31E101-285 D1~D3). 코칭 계획, 하루 목표, 체중 기록,
 * 주간 운동 목표, 주간 운동 판정, 주간 리포트, 마지막 끼니 추천, 다시 추천 장, 추천 항목, 주간 재조정 기록 열 테이블이다(S15P31E101-460 D10,
 * S15P31E101-474 D8, S15P31E101-497, S15P31E101-513). 다시 추천 장만 부모 추천을 외래 키로 참조한다. 장에는 member_id가
 * 없으므로 부모 추천 ID로 먼저 지운다.
 *
 * <p>열 테이블을 한 트랜잭션에서 지운다. 중간에 실패하면 모두 롤백되고 다시 불러도 결과가 같다. 탈퇴가 커밋된 뒤의 핸들러에서 부르므로 {@link
 * CoachingPlanWriter}처럼 항상 새 트랜잭션을 연다. 끝난 트랜잭션에 참여하면 삭제가 반영되지 않는다.
 *
 * <p>진행 중인 하루 목표 판정이 행을 잠그고 있으면 그 커밋을 기다렸다가 판정된 행까지 지운다. 두 테이블에 쓰는 다시 계산·주간 재조정({@link
 * PlanAdjustmentWriter})과 직접 수정({@link CoachingPlanWriter#setManualTarget})은 {@link PlanLocks}로 하루
 * 목표, 계획 순서로 잠가 이 삭제 순서와 같다. 그래서 기다림이 순환하지 않는다(D5, S15P31E101-313, S15P31E101-499). 탈퇴 커밋 전에 시작한
 * 쓰기가 이 삭제보다 늦게 커밋되면 그 행은 남는다. 알려진 한계이며 매일 도는 {@link CoachingWithdrawalCleanupScheduler}가 지운다(D10).
 */
@Service
@RequiredArgsConstructor
public class CoachingMemberEraser {

    private final CoachingPlanRepository planRepository;
    private final DailyGoalRepository dailyGoalRepository;
    private final WeightRecordRepository weightRecordRepository;
    private final WeeklyWorkoutGoalRepository weeklyWorkoutGoalRepository;
    private final WeeklyWorkoutJudgmentRepository weeklyWorkoutJudgmentRepository;
    private final WeeklyReportRepository weeklyReportRepository;
    private final LastMealRecommendationRepository lastMealRecommendationRepository;
    private final com.ssafy.kkugi.domain.coaching.model.LastMealRefreshPageRepository
            lastMealRefreshPageRepository;
    private final PlanAdjustmentRepository planAdjustmentRepository;
    private final com.ssafy.kkugi.domain.coaching.model.LastMealRecommendationItemRepository
            lastMealItems;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void erase(long memberId) {
        dailyGoalRepository.deleteAllOfMember(memberId);
        planRepository.deleteAllOfMember(memberId);
        weightRecordRepository.deleteAllOfMember(memberId);
        weeklyWorkoutJudgmentRepository.deleteAllOfMember(memberId);
        weeklyWorkoutGoalRepository.deleteAllOfMember(memberId);
        weeklyReportRepository.deleteAllOfMember(memberId);
        lastMealItems.deleteAllOfMember(memberId);
        lastMealRefreshPageRepository.deleteAllOfMember(memberId);
        lastMealRecommendationRepository.deleteAllOfMember(memberId);
        planAdjustmentRepository.deleteAllOfMember(memberId);
    }
}

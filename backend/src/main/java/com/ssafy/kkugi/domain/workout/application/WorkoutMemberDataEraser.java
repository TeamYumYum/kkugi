package com.ssafy.kkugi.domain.workout.application;

import com.ssafy.kkugi.domain.workout.model.AiRoutinePassEntryRepository;
import com.ssafy.kkugi.domain.workout.model.AiRoutinePassRepository;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationJobRepository;
import com.ssafy.kkugi.domain.workout.model.AiRoutineRecommendationRepository;
import com.ssafy.kkugi.domain.workout.model.PersonalRecordRepository;
import com.ssafy.kkugi.domain.workout.model.RoutineRepository;
import com.ssafy.kkugi.domain.workout.model.WorkoutMemberLockRepository;
import com.ssafy.kkugi.domain.workout.model.WorkoutScheduleRepository;
import com.ssafy.kkugi.domain.workout.model.WorkoutSessionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 탈퇴한 회원의 운동 데이터를 모두 지운다(REQ-MEMBER-10, Q-NF-04, S15P31E101-284). 일정, 완료 기록(삭제 표식 세션 포함), 루틴, AI 추천
 * 결과와 작업, 이용권을 지우고 공용 운동 카탈로그는 지우지 않는다.
 *
 * <p>순서는 외래 키를 따른다. 일정이 루틴과 세션을 함께 참조하므로 먼저 지우고, 기록 계층(세트 → 종목 → 기록 → 세션)과 루틴 계층(목표 → 종목 → 루틴)을
 * 지운다. 일정은 회원 ID로만 고른다. 일정은 본인 루틴과 본인 세션만 가리키므로 다른 회원의 일정이 이 회원의 행을 참조하지 않는다(플랜 D3).
 *
 * <p>탈퇴 커밋 뒤 이벤트 핸들러가 부르므로 새 트랜잭션 하나에서 모두 지운다. 이미 끝난 트랜잭션에 참여하면 삭제가 커밋되지 않는다. 중간에 실패하면 전부 롤백된다. 다시
 * 불러도 지울 행이 없을 뿐 실패하지 않는다.
 *
 * <p>알려진 한계: 탈퇴 전에 게이트를 통과한 쓰기가 이 삭제보다 늦게 커밋되면 그 행이 남는다. 남은 행은 매일 도는 {@link
 * WorkoutWithdrawalCleanupScheduler}가 지운다(플랜 7장 결정, S15P31E101-290).
 */
@Service
@RequiredArgsConstructor
public class WorkoutMemberDataEraser {

    private final WorkoutMemberLockRepository memberLocks;
    private final WorkoutScheduleRepository schedules;
    private final WorkoutSessionRepository sessions;
    private final RoutineRepository routines;
    private final PersonalRecordRepository personalRecords;
    private final AiRoutineRecommendationJobRepository aiRecommendationJobs;
    private final AiRoutineRecommendationRepository aiRecommendations;
    private final AiRoutinePassRepository aiRoutinePasses;
    private final AiRoutinePassEntryRepository aiRoutinePassEntries;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void erase(Long memberId) {
        if (memberId == null) {
            throw new IllegalArgumentException("회원 ID가 필요하다");
        }
        // 진행 중인 운동 기록 저장이 끝난 뒤에 지운다. 잠금 행이 생기기 전에 저장한 회원은 행이 없고, 그때는 기다리지 않고 지운다
        memberLocks.findForUpdateByMemberId(memberId);
        schedules.deleteAllOwnedBy(memberId);
        // PR 행이 세션을 참조한다. 세션보다 먼저 지워야 외래 키에 막히지 않는다(S15P31E101-562 리뷰 R1 F1)
        personalRecords.deleteAllOwnedBy(memberId);
        sessions.deleteRecordSetsOwnedBy(memberId);
        sessions.deleteRecordExercisesOwnedBy(memberId);
        sessions.deleteRecordsOwnedBy(memberId);
        sessions.deleteAllOwnedBy(memberId);
        routines.deleteTargetsOwnedBy(memberId);
        routines.deleteExercisesOwnedBy(memberId);
        routines.deleteAllOwnedBy(memberId);
        // 작업 행이 추천을 참조하므로 작업을 먼저 지운다(S15P31E101-807). 작업에는 설문 같은 건강 정보가 남아 있을 수 있다
        aiRecommendationJobs.deleteAllOwnedBy(memberId);
        aiRecommendations.deleteAllOwnedBy(memberId);
        aiRoutinePassEntries.deleteAllOwnedBy(memberId);
        aiRoutinePasses.deleteAllOwnedBy(memberId);
        memberLocks.deleteAllOwnedBy(memberId);
    }
}

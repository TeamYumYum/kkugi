package com.ssafy.kkugi.domain.workout.model;

import java.util.List;

/** 운동 저장소가 같은 트랜잭션에서 사용하는 PR 이력 포트다. */
public interface PersonalRecordRepository {
    List<PersonalRecordJudge.Best> findHighestWeights(
            long memberId, List<PersonalRecordJudge.Key> keys);

    /**
     * 탈퇴한 회원의 PR 이력을 지운다.
     *
     * <p>세션을 물리 삭제하기 전에 먼저 불러야 한다. PR 행이 세션을 참조하므로 남겨 두면 세션 삭제가 외래 키에 막히고, 탈퇴 정리 트랜잭션 전체가 되돌아간다(리뷰
     * R1 F1).
     */
    int deleteAllOwnedBy(long memberId);

    boolean insertPersonalRecordIfAbsent(
            long memberId,
            long sessionId,
            PersonalRecordJudge.Candidate candidate,
            PersonalRecord.Kind kind);
}

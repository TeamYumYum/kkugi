package com.ssafy.kkugi.domain.workout.model;

import java.util.List;

/** 운동 저장소가 같은 트랜잭션에서 사용하는 PR 이력 포트다. */
public interface PersonalRecordRepository {
    /**
     * 조합마다 지금까지의 최고 무게를 읽는다. 잠그지 않는다.
     *
     * <p>읽은 값으로 판정해 넣는 동안 같은 회원의 다른 저장이 끼어들지 않도록, 부르는 쪽이 {@link WorkoutMemberLock}을 먼저 잠가야 한다. 여기서
     * 없는 조합을 {@code for update}로 잠그면 이웃한 회원의 첫 기록과 데드락이 난다.
     */
    List<PersonalRecordJudge.Best> findHighestWeights(
            long memberId, List<PersonalRecordJudge.Key> keys);

    /**
     * 탈퇴한 회원의 PR 이력을 지운다.
     *
     * <p>세션을 물리 삭제하기 전에 먼저 불러야 한다. PR 행이 세션을 참조하므로 남겨 두면 세션 삭제가 외래 키에 막히고, 탈퇴 정리 트랜잭션 전체가 되돌아간다(리뷰
     * R1 F1).
     */
    int deleteAllOwnedBy(long memberId);

    /**
     * 종목의 횟수별 현재 PR을 반복 횟수 오름차순으로 읽는다(REQ-WORKOUT-31).
     *
     * <p>{@code kind}를 가리지 않는다. 기준선(BASELINE)도 그 횟수에서 가장 무거운 기록이면 현재 PR로 본다. 누적 PR 횟수를 세는 {@link
     * #countRecordsOwnedBy(long)}이 기준선을 빼는 것과 다르다.
     */
    List<CurrentPersonalRecord> findCurrentRecords(long memberId, long exerciseId);

    /**
     * 회원이 지금까지 세운 PR의 누적 횟수다(Q-GROWTH-07).
     *
     * <p>{@code kind='RECORD'}만 센다. 처음 보는 조합을 담은 기준선(BASELINE)은 PR이 아니라 세지 않는다. 종목과 반복 횟수를 가리지 않고
     * 합산한다.
     */
    long countRecordsOwnedBy(long memberId);

    /**
     * 기록 목록용으로 회원의 여러 세션이 세운 PR 행을 읽는다(S15P31E101-643).
     *
     * <p>{@code kind='RECORD'}만 읽는다. 기준선(BASELINE)은 PR이 아니기 때문이다(Q-GROWTH-07). 세션 수와 관계없이 쿼리 한 번이다.
     * 세션 ID와 함께 회원 ID로도 거른다. 세션 목록이 비어 있으면 쿼리 없이 빈 목록이다.
     */
    List<SessionNewRecord> findRecordsOfSessions(long memberId, List<Long> sessionIds);

    boolean insertPersonalRecordIfAbsent(
            long memberId,
            long sessionId,
            PersonalRecordJudge.Candidate candidate,
            PersonalRecord.Kind kind);
}

package com.ssafy.kkugi.domain.coaching.model;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WeightRecordRepository extends JpaRepository<WeightRecord, Long> {

    /** 그날 기록. 같은 날 다시 기록할 때 바꿀 대상을 찾는다(Q-COACH-15). */
    Optional<WeightRecord> findByMemberIdAndRecordedOn(Long memberId, LocalDate recordedOn);

    /** 가장 최근 날짜의 기록. 회원의 현재 몸무게다(S15P31E101-230). */
    Optional<WeightRecord> findFirstByMemberIdOrderByRecordedOnDesc(Long memberId);

    /** 기간 안의 기록을 날짜 오름차순으로. 양 끝 날짜를 포함한다. */
    List<WeightRecord> findByMemberIdAndRecordedOnBetweenOrderByRecordedOnAsc(
            Long memberId, LocalDate from, LocalDate to);

    /**
     * 탈퇴한 회원의 체중 기록 전부를 지운다(REQ-MEMBER-10, Q-NF-04, S15P31E101-285). 지운 행 수를 돌려준다. 다시 불러도 지울 행이 없을
     * 뿐 실패하지 않는다.
     */
    @Modifying
    @Query("delete from WeightRecord e where e.memberId = :memberId")
    int deleteAllOfMember(@Param("memberId") Long memberId);
}

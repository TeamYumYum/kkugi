package com.ssafy.kkugi.domain.coaching.model;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CoachingPlanRepository extends JpaRepository<CoachingPlan, Long> {

    /** 회원의 열린 계획 버전. 열린 버전은 하나다(모델 문서 1.1). */
    Optional<CoachingPlan> findByMemberIdAndEndedOnIsNull(Long memberId);

    /** 모든 회원의 열린 계획. 자정 판정의 대상이다. */
    List<CoachingPlan> findByEndedOnIsNull();

    /**
     * 탈퇴한 회원의 코칭 계획 버전 전부를 지운다(REQ-MEMBER-10, Q-NF-04, S15P31E101-285). 지운 행 수를 돌려준다. 다시 불러도 지울 행이
     * 없을 뿐 실패하지 않는다.
     */
    @Modifying
    @Query("delete from CoachingPlan e where e.memberId = :memberId")
    int deleteAllOfMember(@Param("memberId") Long memberId);
}

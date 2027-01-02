package com.ssafy.kkugi.domain.coaching.model;

import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CoachingPlanRepository extends JpaRepository<CoachingPlan, Long> {

    /** 회원의 열린 계획 버전. 열린 버전은 하나다(모델 문서 1.1). */
    Optional<CoachingPlan> findByMemberIdAndEndedOnIsNull(Long memberId);

    /**
     * 회원의 열린 계획을 행 잠금으로 읽는다. 대기 켜기·끄기와 다시 계산이 겹쳐도 오래된 값으로 덮어쓰지 않게 한다(플랜 S15P31E101-313 D8). 행 전체를
     * 다시 쓰므로, 잠그지 않으면 늦게 저장한 쪽이 닫힌 버전을 다시 열거나 켜진 대기를 지울 수 있다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from CoachingPlan p where p.memberId = :memberId and p.endedOn is null")
    Optional<CoachingPlan> findOpenForUpdate(@Param("memberId") Long memberId);

    /** 모든 회원의 열린 계획. 자정 판정의 대상이다. */
    List<CoachingPlan> findByEndedOnIsNull();

    /**
     * 열린 계획이 있고 그 주 재조정 기록이 없는 회원(S15P31E101-586). 주간 재조정 배치의 대상이다. 회원마다 기록을 확인하지 않고 쿼리 한 번으로 고른다.
     * 이미 처리한 주에는 빈 목록이라 서버 시작 실행이 DB를 오래 쓰지 않는다.
     */
    @Query(
            "select p.memberId from CoachingPlan p where p.endedOn is null and not exists"
                    + " (select 1 from PlanAdjustment a where a.memberId = p.memberId and a.weekStartDate = :week)"
                    + " order by p.memberId")
    List<Long> findMemberIdsToAdjust(@Param("week") LocalDate week);

    /** 그날 열려 있는 계획이 있고 그날 마지막 끼니 추천이 없는 회원. 추천 배치가 회원마다 추천을 확인하지 않고 쿼리 한 번으로 고른다. */
    @Query(
            "select p.memberId from CoachingPlan p where p.endedOn is null and p.startedOn <= :date"
                    + " and not exists (select 1 from LastMealRecommendation r"
                    + " where r.memberId = p.memberId and r.recommendationDate = :date)"
                    + " order by p.memberId")
    List<Long> findMemberIdsWithoutLastMeal(@Param("date") LocalDate date);

    /** 회원 묶음의 열린 계획을 회원 ID 순서로. */
    List<CoachingPlan> findByMemberIdInAndEndedOnIsNullOrderByMemberId(Collection<Long> memberIds);

    /** 회원의 계획 버전 전부를 시작일 순서로(S15P31E101-460). 첫 버전 시작일이 온보딩일이다. */
    List<CoachingPlan> findByMemberIdOrderByStartedOnAscIdAsc(Long memberId);

    /** 첫 계획 버전 시작일이 {@code lastDay} 이하인 회원(S15P31E101-460 D3). 그 주 일요일까지 온보딩을 마친 회원이다. */
    @Query(
            "select p.memberId from CoachingPlan p group by p.memberId"
                    + " having min(p.startedOn) <= :lastDay order by p.memberId")
    List<Long> findMemberIdsStartedOnOrBefore(@Param("lastDay") LocalDate lastDay);

    /**
     * 탈퇴한 회원의 코칭 계획 버전 전부를 지운다(REQ-MEMBER-10, Q-NF-04, S15P31E101-285). 지운 행 수를 돌려준다. 다시 불러도 지울 행이
     * 없을 뿐 실패하지 않는다.
     */
    @Modifying
    @Query("delete from CoachingPlan e where e.memberId = :memberId")
    int deleteAllOfMember(@Param("memberId") Long memberId);
}

package com.ssafy.kkugi.domain.coaching.model;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WeeklyWorkoutGoalRepository extends JpaRepository<WeeklyWorkoutGoal, Long> {

    /** 그 주에 적용되는 행. 그 주 이하의 가장 늦은 행이다. 처음 정한 주보다 이르면 비어 있다. */
    Optional<WeeklyWorkoutGoal>
            findFirstByMemberIdAndEffectiveWeekStartDateLessThanEqualOrderByEffectiveWeekStartDateDesc(
                    Long memberId, LocalDate weekStart);

    /** 그 주부터 시작하는 행. 다음 주 행을 고칠지 새로 만들지 가린다. */
    Optional<WeeklyWorkoutGoal> findByMemberIdAndEffectiveWeekStartDate(
            Long memberId, LocalDate weekStart);

    /** 목표를 한 번이라도 정했는가. 처음 설정인지 가린다(첫 주 혜택은 한 번). */
    boolean existsByMemberId(Long memberId);

    /** 그 주에 목표가 있던 회원. 그 주 이하에 목표 행이 있으면 목표가 있다. 주 마감 판정의 대상이다(S15P31E101-259 D6). */
    @Query(
            "select distinct g.memberId from WeeklyWorkoutGoal g where g.effectiveWeekStartDate <= :weekStart")
    List<Long> findMemberIdsWithGoalOn(@Param("weekStart") LocalDate weekStart);
}

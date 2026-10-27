package com.ssafy.kkugi.domain.coaching.model;

import java.time.LocalDate;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WeeklyWorkoutJudgmentRepository
        extends JpaRepository<WeeklyWorkoutJudgment, Long> {

    boolean existsByMemberIdAndWeekStartDate(Long memberId, LocalDate weekStartDate);
}

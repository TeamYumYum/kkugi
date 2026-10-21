package com.ssafy.kkugi.domain.coaching.model;

import java.time.LocalDate;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DailyGoalRepository extends JpaRepository<DailyGoal, Long> {

    Optional<DailyGoal> findByMemberIdAndGoalDate(Long memberId, LocalDate goalDate);
}

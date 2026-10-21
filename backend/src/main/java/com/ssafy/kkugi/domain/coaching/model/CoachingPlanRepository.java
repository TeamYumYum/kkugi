package com.ssafy.kkugi.domain.coaching.model;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface CoachingPlanRepository extends JpaRepository<CoachingPlan, Long> {

    /** 회원의 열린 계획 버전. 열린 버전은 하나다(모델 문서 1.1). */
    Optional<CoachingPlan> findByMemberIdAndEndedOnIsNull(Long memberId);
}

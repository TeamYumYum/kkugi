package com.ssafy.kkugi.domain.coaching.model;

import java.time.LocalDate;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WeightRecordRepository extends JpaRepository<WeightRecord, Long> {

    /** 그날 기록. 같은 날 다시 기록할 때 바꿀 대상을 찾는다(Q-COACH-15). */
    Optional<WeightRecord> findByMemberIdAndRecordedOn(Long memberId, LocalDate recordedOn);
}

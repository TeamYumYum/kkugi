package com.ssafy.kkugi.domain.workout.model;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/** 이용권 이력(ADR-0038). */
public interface AiRoutinePassEntryRepository extends JpaRepository<AiRoutinePassEntry, Long> {

    boolean existsByTypeAndSourceId(AiRoutinePassEntryType type, Long sourceId);

    Optional<AiRoutinePassEntry> findByTypeAndSourceId(AiRoutinePassEntryType type, Long sourceId);

    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from AiRoutinePassEntry e where e.memberId = :memberId")
    int deleteAllOwnedBy(@Param("memberId") Long memberId);
}

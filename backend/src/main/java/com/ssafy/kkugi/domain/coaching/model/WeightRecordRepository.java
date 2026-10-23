package com.ssafy.kkugi.domain.coaching.model;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WeightRecordRepository extends JpaRepository<WeightRecord, Long> {

    /** 그날 기록. 같은 날 다시 기록할 때 바꿀 대상을 찾는다(Q-COACH-15). */
    Optional<WeightRecord> findByMemberIdAndRecordedOn(Long memberId, LocalDate recordedOn);

    /** 그 날짜보다 늦은 기록이 있는가. 같은 날짜는 세지 않는다. 저장한 기록이 가장 최근인지 가린다(S15P31E101-230). */
    boolean existsByMemberIdAndRecordedOnAfter(Long memberId, LocalDate recordedOn);

    /** 기간 안의 기록을 날짜 오름차순으로. 양 끝 날짜를 포함한다. */
    List<WeightRecord> findByMemberIdAndRecordedOnBetweenOrderByRecordedOnAsc(
            Long memberId, LocalDate from, LocalDate to);
}

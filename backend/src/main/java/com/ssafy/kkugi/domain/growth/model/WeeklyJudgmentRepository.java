package com.ssafy.kkugi.domain.growth.model;

import java.time.LocalDate;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface WeeklyJudgmentRepository extends JpaRepository<WeeklyJudgment, Long> {

    boolean existsByMemberIdAndWeekStartDate(Long memberId, LocalDate weekStartDate);

    /** 운동 스트릭을 다시 셀 때 읽는 그 회원의 주간 판정 기록 전체. 유일 키가 member_id로 시작해 인덱스를 탄다. */
    List<WeeklyJudgment> findAllByMemberIdOrderByWeekStartDateAsc(Long memberId);
}

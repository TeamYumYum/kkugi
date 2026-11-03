package com.ssafy.kkugi.domain.coaching.model;

import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface WeeklyReportRepository extends JpaRepository<WeeklyReport, Long> {

    boolean existsByMemberIdAndWeekStartDate(Long memberId, LocalDate weekStartDate);

    Optional<WeeklyReport> findByMemberIdAndWeekStartDate(Long memberId, LocalDate weekStartDate);

    Optional<WeeklyReport> findFirstByMemberIdOrderByWeekStartDateDesc(Long memberId);

    /** 그 주 리포트 중 도착 알림을 보내지 않은 행을 잠가 읽는다. 알림 작업이 겹쳐도 한 번만 보낸다(S15P31E101-460 D8). */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            "select r from WeeklyReport r where r.weekStartDate = :weekStartDate"
                    + " and r.notifiedAt is null order by r.id")
    List<WeeklyReport> findUnnotifiedForUpdate(@Param("weekStartDate") LocalDate weekStartDate);

    @Modifying
    @Query("delete from WeeklyReport e where e.memberId = :memberId")
    int deleteAllOfMember(@Param("memberId") Long memberId);
}

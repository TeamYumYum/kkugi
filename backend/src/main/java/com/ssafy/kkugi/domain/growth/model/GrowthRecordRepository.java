package com.ssafy.kkugi.domain.growth.model;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GrowthRecordRepository extends JpaRepository<GrowthRecord, Long> {

    boolean existsByMemberId(Long memberId);

    Optional<GrowthRecord> findByMemberId(Long memberId);

    /**
     * 판정 결과를 반영할 성장 기록. 커밋할 때 스트릭 값이 바뀌지 않았어도 버전을 올리고 읽은 버전과 비교한다. 늦게 온 결과가 혼자서는 스트릭을 바꾸지 않아도, 동시에
     * 상대의 결과 없이 센 쪽이 충돌을 알아채게 하기 위해서다(플랜 설계 결정 8, T28).
     */
    @Lock(LockModeType.OPTIMISTIC_FORCE_INCREMENT)
    @Query("select g from GrowthRecord g where g.memberId = :memberId")
    Optional<GrowthRecord> findForJudgmentByMemberId(@Param("memberId") Long memberId);
}

package com.ssafy.kkugi.domain.growth.model;

import jakarta.persistence.LockModeType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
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

    /**
     * 성장 기록이 있는 회원 ID를 {@code after}보다 큰 것부터 오름차순으로 나눠 읽는다. 전체 회원을 도는 처리가 한 번에 다 읽지 않게 하려는
     * 것이다(S15P31E101-790 플랜 D12). 쪽 번호 대신 마지막으로 읽은 ID를 넘기므로, 도는 중에 회원이 늘거나 줄어도 건너뛰거나 두 번 읽지 않는다.
     */
    @Query("select g.memberId from GrowthRecord g where g.memberId > :after order by g.memberId")
    List<Long> findMemberIdsAfter(@Param("after") Long after, Pageable page);

    /**
     * 탈퇴한 회원의 성장 기록을 지운다(REQ-MEMBER-10, Q-NF-04, S15P31E101-285). 지운 행 수를 돌려준다. 다시 불러도 지울 행이 없을 뿐
     * 실패하지 않는다.
     */
    @Modifying
    @Query("delete from GrowthRecord e where e.memberId = :memberId")
    int deleteAllOfMember(@Param("memberId") Long memberId);
}

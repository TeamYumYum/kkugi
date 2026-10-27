package com.ssafy.kkugi.domain.growth.model;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface GrowthMemberLockRepository extends JpaRepository<GrowthMemberLock, Long> {

    boolean existsByMemberId(Long memberId);

    /**
     * 그 회원의 Growth 처리 순서를 잡는 행 잠금(설계 9·10). 먼저 잡은 쪽이 커밋할 때까지 뒤에 온 쪽이 기다린다. 기다린 쪽은 상대가 쓴 판정 기록과 성장
     * 기록을 모두 보고 나서 자기 처리를 시작하므로, 이력을 읽는 시점과 성장 기록을 쓰는 시점 사이에 상대의 결과가 끼어들지 않는다.
     *
     * <p>잠금 행이 아직 없으면 비어 있는 값이 돌아온다. 행을 만드는 일은 업무 트랜잭션 밖의 짧은 트랜잭션이 맡는다(설계 10).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select l from GrowthMemberLock l where l.memberId = :memberId")
    Optional<GrowthMemberLock> findForUpdateByMemberId(@Param("memberId") Long memberId);

    /**
     * 탈퇴한 회원의 처리 잠금 행을 지운다. 잠금을 잡은 트랜잭션의 마지막에 부른다(REQ-MEMBER-10, Q-NF-04, S15P31E101-285). 지운 행 수를
     * 돌려준다. 다시 불러도 지울 행이 없을 뿐 실패하지 않는다.
     */
    @Modifying
    @Query("delete from GrowthMemberLock e where e.memberId = :memberId")
    int deleteAllOfMember(@Param("memberId") Long memberId);
}

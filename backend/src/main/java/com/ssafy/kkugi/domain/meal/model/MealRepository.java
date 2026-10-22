package com.ssafy.kkugi.domain.meal.model;

import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** 식사 기록 저장소. 쓰는 메서드만 연다. */
public interface MealRepository extends Repository<Meal, Long> {

    Meal save(Meal meal);

    /** 쓰기 트랜잭션 안에서 유일 제약과 낙관적 잠금의 실패를 바로 드러낸다. */
    Meal saveAndFlush(Meal meal);

    Optional<Meal> findByClientUuid(String clientUuid);

    /** 회원 자신의 식사를 쓰기 잠금으로 읽는다. 삭제된 식사도 반복 삭제와 수정 오류 판정에 필요하다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Meal m where m.id = :id and m.memberId = :memberId")
    Optional<Meal> findOwnForUpdate(@Param("id") Long id, @Param("memberId") Long memberId);

    /** 그 회원의 지우지 않은 식사. 다른 회원의 식사와 지운 식사는 없는 것과 같다(REQ-NF-02). 항목을 함께 읽는다. */
    @EntityGraph(attributePaths = "items")
    @Query(
            "select m from Meal m"
                    + " where m.id = :id and m.memberId = :memberId and m.deletedAt is null")
    Optional<Meal> findActiveByIdAndMemberId(
            @Param("id") long id, @Param("memberId") long memberId);

    /**
     * 식사한 시각이 {@code from} 이상 {@code to} 미만인 그 회원의 지우지 않은 식사. 시각 오름차순, 같으면 ID 오름차순이다. 항목을 함께 읽어 식사
     * 수만큼 항목 쿼리를 내지 않는다.
     */
    @EntityGraph(attributePaths = "items")
    @Query(
            "select m from Meal m"
                    + " where m.memberId = :memberId and m.eatenAt >= :from and m.eatenAt < :to"
                    + " and m.deletedAt is null"
                    + " order by m.eatenAt, m.id")
    List<Meal> findActiveByMemberIdAndEatenAtRange(
            @Param("memberId") long memberId,
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to);
}

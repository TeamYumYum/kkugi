package com.ssafy.kkugi.domain.meal.model;

import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** 식사 기록 저장소. 쓰는 메서드만 연다. */
public interface MealRepository extends Repository<Meal, Long> {

    /** 본인의 지우지 않은 모든 식사를 항목과 함께 읽는다. 누적 영양 합계에 쓴다. */
    @EntityGraph(attributePaths = "items")
    @Query("select m from Meal m where m.memberId = :memberId and m.deletedAt is null")
    List<Meal> findActiveByMemberId(@Param("memberId") long memberId);

    Meal save(Meal meal);

    /** 이 시각 범위에 처음 저장된 식사의 회원. 지운 식사도 센다. 보상 대사(S15P31E101-804)가 쓴다. */
    @Query(
            "select distinct m.memberId from Meal m"
                    + " where m.createdAt >= :from and m.createdAt < :to order by m.memberId")
    List<Long> findMemberIdsCreatedBetween(
            @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /** 쓰기 트랜잭션 안에서 유일 제약과 낙관적 잠금의 실패를 바로 드러낸다. */
    Meal saveAndFlush(Meal meal);

    Optional<Meal> findByClientUuid(String clientUuid);

    /** 사진 인식을 이미 쓴 식사가 있는지. 지운 식사도 센다. 사진 인식 하나로는 식사를 하나만 만든다(모델 1.1). */
    boolean existsByPhotoRecognitionId(Long photoRecognitionId);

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

    /**
     * 회원 묶음의 기간 섭취를 회원마다 한 행으로 집계한다. 지우지 않은 식사가 없는 회원은 빠진다. 칼로리는 {@link Meal#totalNutrition()}과 같이
     * 항목마다 정수로 반올림한 뒤 더한다.
     */
    @Query(
            "select new com.ssafy.kkugi.domain.meal.model.MemberIntake(m.memberId,"
                    + " coalesce(sum(round(i.nutritionPer100g.kcal * i.amount.grams / 100, 0)), 0),"
                    + " max(m.eatenAt))"
                    + " from Meal m left join m.items i"
                    + " where m.memberId in :memberIds and m.eatenAt >= :from and m.eatenAt < :to"
                    + " and m.deletedAt is null"
                    + " group by m.memberId")
    List<MemberIntake> sumActiveByMemberIdsAndEatenAtRange(
            @Param("memberIds") Collection<Long> memberIds,
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to);

    /**
     * Admin 공개 조회 전용(docs/design/models/meal.md 6장). 식사한 시각이 {@code from} 이상 {@code to} 미만인 모든 회원의
     * 사진 식사이며 지운 식사도 넣는다. 검수 화면은 회원을 구분하지 않으므로 회원 조건이 없다. 항목을 함께 읽는다.
     */
    @EntityGraph(attributePaths = "items")
    @Query(
            "select m from Meal m"
                    + " where m.photoRecognitionId is not null"
                    + " and m.eatenAt >= :from and m.eatenAt < :to")
    List<Meal> findPhotoMealsByEatenAtRange(
            @Param("from") LocalDateTime from, @Param("to") LocalDateTime to);

    /** Admin 공개 조회 전용. 사진 인식을 가리키는 식사이며 지운 식사도 찾는다. 회원 조건이 없다. 항목을 함께 읽는다. */
    @EntityGraph(attributePaths = "items")
    Optional<Meal> findByPhotoRecognitionId(Long photoRecognitionId);

    /** 회원 자신의 식사만 찾는다. 다른 회원의 식사는 없는 식사와 같게 비어 있다(REQ-NF-02). */
    Optional<Meal> findByIdAndMemberId(Long id, Long memberId);

    /**
     * 회원 자신의 식사를 쓰기 잠금(SELECT ... FOR UPDATE)과 함께 찾는다. 다른 회원의 식사는 없는 식사와 같게 비어 있다(REQ-NF-02). 같은
     * 식사의 수정·삭제가 이 잠금에서 한 줄로 서고, 잠금을 기다린 쪽은 앞 쪽이 커밋한 상태를 읽는다. 잠금은 트랜잭션이 끝날 때 풀리므로 쓰기 트랜잭션 안에서만 부른다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from Meal m where m.id = :id and m.memberId = :memberId")
    Optional<Meal> findOwnForUpdate(@Param("id") Long id, @Param("memberId") Long memberId);

    /**
     * 탈퇴 처리 전용(REQ-NF-09, Q-NF-04). 그 회원의 사진 식사(지운 식사 포함)에서 회원 ID만 지운다. 항목과 삭제 표식은 그대로 둔다. 버전을 올려,
     * 이 문장보다 먼저 식사를 읽은 저장이 늦게 쓰면서 회원 ID를 되살리지 못하게 한다(낙관적 잠금 실패). 다시 실행하면 대상이 없다.
     *
     * @return 바꾼 식사 수
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            "update Meal m set m.memberId = null, m.version = m.version + 1"
                    + " where m.memberId = :memberId and m.photoRecognitionId is not null")
    int clearMemberIdOfPhotoMeals(@Param("memberId") long memberId);

    /**
     * 탈퇴 처리 전용. 그 회원의 사진 없는 식사(지운 식사 포함)의 항목을 지운다. 외래 키 순서상 {@link #deleteMealsWithoutPhoto}보다 먼저
     * 부른다. 항목은 식별자 없는 요소 컬렉션이라 테이블로 직접 지운다.
     *
     * @return 지운 항목 수
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            value =
                    "delete from meal_item where meal_id in (select m.id from meal m"
                            + " where m.member_id = :memberId and m.photo_recognition_id is null)",
            nativeQuery = true)
    int deleteItemsOfMealsWithoutPhoto(@Param("memberId") long memberId);

    /**
     * 탈퇴 처리 전용. 그 회원의 사진 없는 식사(지운 식사 포함)를 지운다. 항목은 {@link #deleteItemsOfMealsWithoutPhoto}로 먼저 지운다.
     *
     * @return 지운 식사 수
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from Meal m where m.memberId = :memberId and m.photoRecognitionId is null")
    int deleteMealsWithoutPhoto(@Param("memberId") long memberId);
}

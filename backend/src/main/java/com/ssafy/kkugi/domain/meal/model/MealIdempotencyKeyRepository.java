package com.ssafy.kkugi.domain.meal.model;

import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface MealIdempotencyKeyRepository extends Repository<MealIdempotencyKey, Long> {

    Optional<MealIdempotencyKey> findByMemberIdAndIdempotencyKey(
            long memberId, String idempotencyKey);

    /** 쓰기 잠금(SELECT ... FOR UPDATE)과 함께 찾는다. 완료가 넘겨받기와 한 줄로 서게 쓰기 트랜잭션 안에서만 부른다. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query(
            "select k from MealIdempotencyKey k"
                    + " where k.memberId = :memberId and k.idempotencyKey = :key")
    Optional<MealIdempotencyKey> findForUpdate(
            @Param("memberId") long memberId, @Param("key") String idempotencyKey);

    MealIdempotencyKey save(MealIdempotencyKey key);

    /**
     * 끝나지 않은 시작 줄을 넘겨받는다. 읽은 뒤에 다른 요청이 넘겨받거나 완료했으면 시작 시각이나 상태가 달라 바꾸지 않는다. 그래서 동시에 넘겨받으려 한 요청 중 하나만
     * 1을 받는다.
     *
     * @return 넘겨받았으면 1, 아니면 0
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            "update MealIdempotencyKey k set k.createdAt = :now, k.expiresAt = :expiresAt"
                    + " where k.id = :id and k.status = :started and k.createdAt = :observed")
    int takeOver(
            @Param("id") long id,
            @Param("started") MealIdempotencyKey.Status started,
            @Param("observed") LocalDateTime observedStartedAt,
            @Param("now") LocalDateTime now,
            @Param("expiresAt") LocalDateTime expiresAt);

    /** 그 시각에 시작한 요청의 시작 줄만 지운다. 다른 요청이 넘겨받은 줄과 성공한 줄은 그대로 둔다. */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query(
            "delete from MealIdempotencyKey k where k.memberId = :memberId"
                    + " and k.idempotencyKey = :key and k.status = :started"
                    + " and k.createdAt = :leaseStartedAt")
    int deleteStart(
            @Param("memberId") long memberId,
            @Param("key") String idempotencyKey,
            @Param("started") MealIdempotencyKey.Status started,
            @Param("leaseStartedAt") LocalDateTime leaseStartedAt);

    /**
     * 만료된 줄을 바로 지운다. 엔티티를 지우면 DELETE가 새 줄의 INSERT보다 늦게 나가 자기 줄과 유니크 제약이 충돌한다. 읽은 뒤에 다른 요청이 넘겨받아 만료
     * 시각을 늘린 줄은 지우지 않는다.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("delete from MealIdempotencyKey k where k.id = :id and k.expiresAt <= :now")
    int deleteExpired(@Param("id") long id, @Param("now") LocalDateTime now);

    @Query("select k.id from MealIdempotencyKey k where k.expiresAt <= :now order by k.id")
    List<Long> findExpiredIds(@Param("now") LocalDateTime now, Pageable pageable);

    @Modifying
    @Query("delete from MealIdempotencyKey k where k.id in :ids")
    void deleteByIdIn(@Param("ids") List<Long> ids);
}

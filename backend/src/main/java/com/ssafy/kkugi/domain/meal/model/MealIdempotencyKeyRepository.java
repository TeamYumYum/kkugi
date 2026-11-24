package com.ssafy.kkugi.domain.meal.model;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface MealIdempotencyKeyRepository extends Repository<MealIdempotencyKey, Long> {

    Optional<MealIdempotencyKey> findByMemberIdAndIdempotencyKey(
            long memberId, String idempotencyKey);

    MealIdempotencyKey save(MealIdempotencyKey key);

    void delete(MealIdempotencyKey key);

    @Query("select k.id from MealIdempotencyKey k where k.expiresAt <= :now order by k.id")
    List<Long> findExpiredIds(@Param("now") LocalDateTime now, Pageable pageable);

    @Modifying
    @Query("delete from MealIdempotencyKey k where k.id in :ids")
    void deleteByIdIn(@Param("ids") List<Long> ids);
}

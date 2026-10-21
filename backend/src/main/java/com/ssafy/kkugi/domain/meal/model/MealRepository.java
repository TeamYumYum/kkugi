package com.ssafy.kkugi.domain.meal.model;

import java.util.Optional;
import org.springframework.data.repository.Repository;

/** 식사 기록 저장소. 쓰는 메서드만 연다. */
public interface MealRepository extends Repository<Meal, Long> {

    Meal save(Meal meal);

    /** 쓰기 트랜잭션 안에서 유일 제약과 낙관적 잠금의 실패를 바로 드러낸다. */
    Meal saveAndFlush(Meal meal);

    Optional<Meal> findByClientUuid(String clientUuid);
}

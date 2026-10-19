package com.ssafy.kkugi.domain.meal.model;

import java.util.Optional;
import org.springframework.data.repository.Repository;

/** 식사 기록 저장소. 쓰는 메서드만 연다. */
public interface MealRepository extends Repository<Meal, Long> {

    Meal save(Meal meal);

    Optional<Meal> findByClientUuid(String clientUuid);
}

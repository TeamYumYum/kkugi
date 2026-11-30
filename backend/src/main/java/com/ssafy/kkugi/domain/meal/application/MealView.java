package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.model.Meal;
import com.ssafy.kkugi.domain.meal.model.MealItem;
import com.ssafy.kkugi.domain.meal.model.MealType;
import com.ssafy.kkugi.domain.meal.model.Nutrition;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 식사의 읽기 값. 쓰기 트랜잭션 안에서 만들어 트랜잭션 밖에서 항목을 지연 로딩하지 않게 한다.
 *
 * @param eatenAt 한국 시간
 * @param clientRevision 지금 적용된 저장 순번
 * @param version 수정·삭제 조건부 쓰기에 쓰는 행 버전
 * @param photo 사진과 원본 인식. 사진 없는 식사면 없다
 */
public record MealView(
        long id,
        String clientUuid,
        int clientRevision,
        long version,
        LocalDateTime eatenAt,
        MealType mealType,
        List<MealItem> items,
        Nutrition totalNutrition,
        MealPhotoView photo) {

    static long versionOf(Meal meal) {
        Long version = meal.getVersion();
        return version == null ? 0L : version;
    }

    static MealView from(Meal meal, MealPhotoView photo) {
        return new MealView(
                meal.getId(),
                meal.getClientUuid(),
                meal.getClientRevision(),
                versionOf(meal),
                meal.getEatenAt(),
                meal.getMealType(),
                meal.getItems(),
                meal.totalNutrition(),
                photo);
    }
}

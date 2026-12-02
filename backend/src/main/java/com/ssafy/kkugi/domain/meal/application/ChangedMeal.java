package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.model.Meal;
import com.ssafy.kkugi.domain.meal.model.MealItem;
import com.ssafy.kkugi.domain.meal.model.MealType;
import com.ssafy.kkugi.domain.meal.model.Nutrition;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 고친 뒤 식사의 읽기 값. 쓰기 트랜잭션 안에서 만들어 트랜잭션 밖에서 항목을 지연 로딩하지 않게 한다.
 *
 * @param eatenAt 한국 시간
 * @param version 수정·삭제 조건부 쓰기에 쓰는 행 버전
 */
public record ChangedMeal(
        long id,
        String clientUuid,
        long version,
        LocalDateTime eatenAt,
        MealType mealType,
        List<MealItem> items,
        Nutrition totalNutrition,
        MealPhotoView photo) {

    public ChangedMeal(
            long id,
            String clientUuid,
            long version,
            LocalDateTime eatenAt,
            MealType mealType,
            List<MealItem> items,
            Nutrition totalNutrition) {
        this(id, clientUuid, version, eatenAt, mealType, items, totalNutrition, null);
    }

    /** 사진 읽기 값만 바꾼 사본. 멱등 재생에서 사진 주소를 새로 서명할 때 쓴다. */
    ChangedMeal withPhoto(MealPhotoView newPhoto) {
        return new ChangedMeal(
                id, clientUuid, version, eatenAt, mealType, items, totalNutrition, newPhoto);
    }

    static ChangedMeal from(Meal meal, MealPhotoView photo) {
        return new ChangedMeal(
                meal.getId(),
                meal.getClientUuid(),
                MealView.versionOf(meal),
                meal.getEatenAt(),
                meal.getMealType(),
                meal.getItems(),
                meal.totalNutrition(),
                photo);
    }
}

package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.model.Meal;
import com.ssafy.kkugi.domain.meal.model.MealItem;
import com.ssafy.kkugi.domain.meal.model.MealType;
import com.ssafy.kkugi.domain.meal.model.Nutrition;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 조회한 식사 하나의 읽기 값. 읽기 트랜잭션 안에서 만들어 트랜잭션 밖에서 항목을 지연 로딩하지 않게 한다.
 *
 * @param eatenAt 한국 시간
 * @param version 수정·삭제 조건부 쓰기에 쓰는 행 버전
 * @param totalNutrition 반올림한 항목 값의 합(Q-MEAL-19)
 * @param photo 사진과 원본 인식. 사진 없는 식사면 없다
 */
public record MealDetailView(
        long id,
        String clientUuid,
        long version,
        LocalDateTime eatenAt,
        MealType mealType,
        List<MealItem> items,
        Nutrition totalNutrition,
        MealPhotoView photo) {

    static MealDetailView from(Meal meal, MealPhotoView photo) {
        return new MealDetailView(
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

package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.model.NutritionPer100g;
import java.util.List;

/** 저장소의 페이지 타입과 엔티티를 호출부에 노출하지 않는 음식 검색 결과. */
public record FoodSearchResult(List<Item> items, int page, int size, long totalElements) {

    public FoodSearchResult {
        items = List.copyOf(items);
    }

    public record Item(Long id, String name, NutritionPer100g nutritionPer100g) {}
}

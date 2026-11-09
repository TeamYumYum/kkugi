package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.model.Food;
import com.ssafy.kkugi.domain.meal.model.FoodRepository;
import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class FoodSearchService {

    private final FoodRepository foodRepository;

    /**
     * 음식 검색(REQ-MEAL-06). 이름이나 업체명에 검색어가 들어 있는 음식을 일치 정도순으로 조회한다. 대소문자와 공백을 무시한다.
     *
     * @param keyword 한 글자 이상. 비어 있는지는 presentation이 검사한다
     */
    public FoodSearchResult search(String keyword, int page, int size) {
        String normalized = keyword.replaceAll("(?U)\\s", "").toLowerCase(Locale.ROOT);
        String escaped = escapeLike(normalized);
        Page<Food> foods =
                foodRepository.search(
                        normalized, escaped + "%", "%" + escaped + "%", PageRequest.of(page, size));
        return new FoodSearchResult(
                foods.getContent().stream()
                        .map(
                                food ->
                                        new FoodSearchResult.Item(
                                                food.getId(),
                                                food.searchName(),
                                                food.getNutritionPer100g()))
                        .toList(),
                foods.getNumber(),
                foods.getSize(),
                foods.getTotalElements());
    }

    /** %와 _를 와일드카드가 아니라 글자로 찾도록 이스케이프한다. 이스케이프 문자는 운동 검색과 같은 !다. */
    private static String escapeLike(String value) {
        return value.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }
}

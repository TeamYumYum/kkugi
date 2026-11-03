package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.model.Food;
import com.ssafy.kkugi.domain.meal.model.FoodRepository;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Coaching용 음식 영양 조회(S15P31E101-473). */
@Service
@Transactional(readOnly = true)
public class FoodNutritionQueryService {
    private final FoodRepository foodRepository;

    public FoodNutritionQueryService(FoodRepository foodRepository) {
        this.foodRepository = foodRepository;
    }

    /** 제공 중인 음식만 영양과 함께 반환한다(REQ-COACH-08, S15P31E101-473). */
    public List<FoodNutritionView> findActiveFoods(Collection<Long> ids) {
        return foodRepository.findByIdInAndActiveTrue(ids).stream()
                .map(FoodNutritionQueryService::view)
                .toList();
    }

    /** 영양소의 칼로리당 그램 순으로 조회한다. 빈 focus는 제공량과 ID순을 쓴다(REQ-COACH-08, S15P31E101-473). */
    public List<FoodNutritionView> recommendationCandidates(Set<Macro> focus, int limit) {
        if (limit < 1 || limit > 50) {
            throw new IllegalArgumentException("limit은 1 이상 50 이하여야 한다");
        }
        var page = PageRequest.of(0, limit);
        List<Food> foods =
                focus.isEmpty()
                        ? foodRepository.findServingCandidates(page)
                        : foodRepository.findNutritionCandidates(
                                focus.contains(Macro.CARBOHYDRATE) ? 1 : 0,
                                focus.contains(Macro.PROTEIN) ? 1 : 0,
                                focus.contains(Macro.FAT) ? 1 : 0,
                                page);
        return foods.stream().map(FoodNutritionQueryService::view).toList();
    }

    private static FoodNutritionView view(Food food) {
        var n = food.getNutritionPer100g();
        return new FoodNutritionView(
                food.getId(),
                food.getName(),
                n.kcal(),
                n.carbohydrateG(),
                n.proteinG(),
                n.fatG(),
                food.getServingGrams());
    }
}

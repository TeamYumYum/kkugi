package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.model.Food;
import com.ssafy.kkugi.domain.meal.model.FoodRepository;
import java.math.BigDecimal;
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

    /** 환경마다 다른 음식 ID를 역할 표의 원본 식품코드로 조회한다(S15P31E101-583). */
    public List<LastMealFoodView> findActiveFoodsBySourceIds(Collection<String> sourceIds) {
        if (sourceIds.isEmpty()) return List.of();
        return foodRepository.findBySourceIdInAndActiveTrue(sourceIds).stream()
                .sorted(java.util.Comparator.comparing(Food::getSourceId))
                .map(
                        food -> {
                            var n = food.getNutritionPer100g();
                            return new LastMealFoodView(
                                    food.getId(),
                                    food.getSourceId(),
                                    food.getName(),
                                    n.kcal(),
                                    n.carbohydrateG(),
                                    n.proteinG(),
                                    n.fatG(),
                                    food.getServingGrams(),
                                    food.getBrandName() != null);
                        })
                .toList();
    }

    /**
     * focus 영양소의 칼로리당 그램 순으로 조회한다. 100g당 최소 칼로리 미만 음식은 후보에서 뺀다. focus는 비어 있으면 안 된다(REQ-COACH-08,
     * S15P31E101-473).
     */
    public List<FoodNutritionView> recommendationCandidates(
            Set<Macro> focus, int limit, int minKcal) {
        if (focus == null || focus.isEmpty()) {
            throw new IllegalArgumentException("focus는 영양소를 하나 이상 담아야 한다");
        }
        if (limit < 1 || limit > 50) {
            throw new IllegalArgumentException("limit은 1 이상 50 이하여야 한다");
        }
        if (minKcal < 50) {
            throw new IllegalArgumentException("minKcal은 50 이상이어야 한다");
        }
        List<Food> foods =
                foodRepository.findNutritionCandidates(
                        focus.contains(Macro.CARBOHYDRATE) ? 1 : 0,
                        focus.contains(Macro.PROTEIN) ? 1 : 0,
                        focus.contains(Macro.FAT) ? 1 : 0,
                        minKcal,
                        PageRequest.of(0, limit));
        return foods.stream().map(FoodNutritionQueryService::view).toList();
    }

    /**
     * 탄·단·지 열량 비율이 목표 비율(퍼센트, 합 100)에 가까운 음식을 조회한다. 세 영양소가 모두 부족한 날에 골고루 든 한 끼 음식을 고르려고 쓴다. 100g당
     * {@code minKcal} 미만 음식은 뺀다(REQ-COACH-08, S15P31E101-476).
     */
    public List<FoodNutritionView> balancedCandidates(
            BigDecimal carbohydratePercent,
            BigDecimal proteinPercent,
            BigDecimal fatPercent,
            int limit,
            int minKcal) {
        if (carbohydratePercent == null || proteinPercent == null || fatPercent == null) {
            throw new IllegalArgumentException("목표 비율이 필요하다");
        }
        if (limit < 1 || limit > 50) {
            throw new IllegalArgumentException("limit은 1 이상 50 이하여야 한다");
        }
        if (minKcal < 50) {
            throw new IllegalArgumentException("minKcal은 50 이상이어야 한다");
        }
        BigDecimal hundred = BigDecimal.valueOf(100);
        List<Food> foods =
                foodRepository.findBalancedCandidates(
                        carbohydratePercent.divide(hundred),
                        proteinPercent.divide(hundred),
                        fatPercent.divide(hundred),
                        minKcal,
                        PageRequest.of(0, limit));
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

package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.model.Food;
import com.ssafy.kkugi.domain.meal.model.FoodAmount;
import com.ssafy.kkugi.domain.meal.model.FoodRepository;
import com.ssafy.kkugi.domain.meal.model.MealItem;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 항목 입력을 식사 항목으로 바꾼다(docs/design/models/meal.md 3장). 음식 목록의 음식은 제공 중인 음식을 읽어 저장할 때의 이름과 100그램당 영양을
 * 넘기고, 영양은 항목이 계산한다. 폰이 보낸 이름과 영양은 쓰지 않는다.
 */
@Component
@RequiredArgsConstructor
public class MealItemResolver {

    private final FoodRepository foodRepository;

    /**
     * 쓰기 트랜잭션 안에서 제공 중인 음식 ID를 한 번에 읽는다. 없거나 제공을 멈춘 음식이 하나라도 있으면 {@code INVALID_INPUT}이다. 같은 음식을 여러
     * 항목에 담을 수 있다. 읽은 뒤 음식 목록이 다시 적재되면 읽었던 값이 남으며, 모델 3장이 이를 허용한다.
     */
    public List<MealItem> resolve(List<MealItemCommand> commands) {
        Set<Long> foodIds =
                commands.stream()
                        .map(MealItemCommand::foodId)
                        .filter(Objects::nonNull)
                        .collect(Collectors.toSet());
        Map<Long, Food> foods =
                foodIds.isEmpty()
                        ? Map.of()
                        : foodRepository.findByIdInAndActiveTrue(foodIds).stream()
                                .collect(Collectors.toMap(Food::getId, Function.identity()));
        if (foods.size() < foodIds.size()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "음식 목록에서 제공하지 않는 음식 ID다");
        }
        return commands.stream()
                .map(
                        command ->
                                command.foodId() == null
                                        ? MealItem.unlisted(command.foodName())
                                        : listed(foods.get(command.foodId()), command.grams()))
                .toList();
    }

    private static MealItem listed(Food food, int grams) {
        return MealItem.ofFood(
                food.getId(), food.getName(), food.getNutritionPer100g(), new FoodAmount(grams));
    }
}

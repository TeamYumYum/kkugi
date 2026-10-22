package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.model.FoodAmount;
import com.ssafy.kkugi.domain.meal.model.Meal;
import com.ssafy.kkugi.domain.meal.model.MealItem;
import com.ssafy.kkugi.domain.meal.model.MealRepository;
import com.ssafy.kkugi.domain.meal.model.MealType;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 식사 수정·삭제의 짧은 쓰기 트랜잭션. 식사를 쓰기 잠금과 함께 읽어 같은 식사의 수정·삭제를 한 줄로 세우고, 커밋하면 잠금이 풀린다. 경합으로 실패하면 이 트랜잭션은
 * 롤백되고 {@link MealMutationService}가 새 트랜잭션으로 이 메서드를 다시 부른다. 당일 규칙과 삭제 상태는 모델이 확인한다(ADR-0016).
 */
@Component
@RequiredArgsConstructor
public class MealMutationWriter {

    private final MealRepository repository;
    private final MealItemResolver itemResolver;

    @Transactional
    public ChangedMeal change(
            long memberId,
            long mealId,
            LocalDateTime eatenAt,
            MealType mealType,
            List<MealItemCommand> items,
            LocalDateTime now) {
        Meal meal = findOwn(memberId, mealId);
        meal.requireChangeAllowed(now);
        meal.change(eatenAt, mealType, resolveItems(meal.getItems(), items), now);
        return ChangedMeal.from(meal);
    }

    /** 기존 음식 ID는 기록 당시의 이름과 영양을 유지하고, 새 음식 ID만 현재 목록에서 조회한다. */
    private List<MealItem> resolveItems(List<MealItem> previous, List<MealItemCommand> commands) {
        Map<Long, MealItem> snapshots = new LinkedHashMap<>();
        for (MealItem item : previous) {
            if (item.isListed()) {
                snapshots.putIfAbsent(item.getFoodId(), item);
            }
        }
        List<MealItemCommand> newItems =
                commands.stream()
                        .filter(command -> command.foodId() != null)
                        .filter(command -> !snapshots.containsKey(command.foodId()))
                        .toList();
        Iterator<MealItem> resolved = itemResolver.resolve(newItems).iterator();
        List<MealItem> result = new ArrayList<>(commands.size());
        for (MealItemCommand command : commands) {
            if (command.foodId() == null) {
                result.add(MealItem.unlisted(command.foodName()));
                continue;
            }
            MealItem snapshot = snapshots.get(command.foodId());
            result.add(
                    snapshot == null
                            ? resolved.next()
                            : MealItem.ofFood(
                                    snapshot.getFoodId(),
                                    snapshot.getFoodName(),
                                    snapshot.getNutritionPer100g(),
                                    new FoodAmount(command.grams())));
        }
        return result;
    }

    @Transactional
    public void delete(long memberId, long mealId, LocalDateTime now) {
        findOwn(memberId, mealId).delete(now);
    }

    /** 다른 회원의 식사는 없는 식사와 같은 404로 숨긴다(docs/api/conventions.md 5장). */
    private Meal findOwn(long memberId, long mealId) {
        return repository
                .findOwnForUpdate(mealId, memberId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }
}

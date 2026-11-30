package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.event.MealChanged;
import com.ssafy.kkugi.domain.meal.model.Food;
import com.ssafy.kkugi.domain.meal.model.FoodAmount;
import com.ssafy.kkugi.domain.meal.model.FoodRepository;
import com.ssafy.kkugi.domain.meal.model.Meal;
import com.ssafy.kkugi.domain.meal.model.MealItem;
import com.ssafy.kkugi.domain.meal.model.MealRepository;
import com.ssafy.kkugi.domain.meal.model.MealType;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import com.ssafy.kkugi.global.event.DurableEventPublisher;
import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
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
    private final FoodRepository foodRepository;
    private final MealPhotoLookup photoLookup;
    private final DurableEventPublisher events;
    private final EntityManager entityManager;
    private final MealIdempotencyService idempotency;

    /** 식사를 고치면 {@link MealChanged}를 발행한다. 규칙 위반으로 거절된 수정에는 발행하지 않는다. */
    @Transactional
    public ChangedMeal change(
            long memberId,
            long mealId,
            LocalDateTime eatenAt,
            MealType mealType,
            List<MealItemCommand> items,
            LocalDateTime now,
            long expectedVersion) {
        return change(memberId, mealId, eatenAt, mealType, items, now, expectedVersion, null);
    }

    @Transactional
    public ChangedMeal change(
            long memberId,
            long mealId,
            LocalDateTime eatenAt,
            MealType mealType,
            List<MealItemCommand> items,
            LocalDateTime now,
            long expectedVersion,
            MealIdempotencyRequest idempotencyRequest) {
        Meal meal = findOwn(memberId, mealId);
        requireExpectedVersion(meal, expectedVersion);
        meal.requireChangeAllowed(now);
        List<MealItem> resolved = resolveItems(memberId, meal.getItems(), items);
        if (meal.hasSameContent(eatenAt, mealType, resolved)) {
            ChangedMeal unchanged = ChangedMeal.from(meal, photoLookup.photoOf(meal));
            idempotency.completeChange(memberId, idempotencyRequest, unchanged);
            return unchanged;
        }
        meal.change(eatenAt, mealType, resolved, photoLookup.referenceOf(meal), now);
        events.publish(new MealChanged(memberId, meal.getId()));
        entityManager.flush();
        ChangedMeal changed = ChangedMeal.from(meal, photoLookup.photoOf(meal));
        idempotency.completeChange(memberId, idempotencyRequest, changed);
        return changed;
    }

    /** 기존 음식 ID는 저장 당시의 이름과 영양을 유지하고, 새 ID만 현재 목록에서 읽는다. */
    private List<MealItem> resolveItems(
            long memberId, List<MealItem> previous, List<MealItemCommand> commands) {
        Map<Long, MealItem> snapshots = new LinkedHashMap<>();
        for (MealItem item : previous) {
            if (item.isListed()) {
                snapshots.putIfAbsent(item.getFoodId(), item);
            }
        }
        Set<Long> newIds =
                commands.stream()
                        .map(MealItemCommand::foodId)
                        .filter(Objects::nonNull)
                        .filter(id -> !snapshots.containsKey(id))
                        .collect(Collectors.toSet());
        Map<Long, Food> foods =
                newIds.isEmpty()
                        ? Map.of()
                        : foodRepository.findUsableByIdIn(newIds, memberId).stream()
                                .collect(Collectors.toMap(Food::getId, Function.identity()));
        if (foods.size() != newIds.size()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "음식 목록에서 제공하지 않는 음식 ID다");
        }
        return commands.stream()
                .map(
                        command -> {
                            MealItem item;
                            if (command.foodId() == null) {
                                item = MealItem.unlisted(command.foodName());
                            } else {
                                MealItem snapshot = snapshots.get(command.foodId());
                                item =
                                        snapshot != null
                                                ? MealItem.ofFood(
                                                        snapshot.getFoodId(),
                                                        snapshot.getFoodName(),
                                                        snapshot.getNutritionPer100g(),
                                                        new FoodAmount(command.grams()))
                                                : MealItem.ofFood(
                                                        command.foodId(),
                                                        foods.get(command.foodId()).getName(),
                                                        foods.get(command.foodId())
                                                                .getNutritionPer100g(),
                                                        new FoodAmount(command.grams()));
                            }
                            return command.isFromCandidate()
                                    ? item.fromCandidate(
                                            command.candidateRegionNo(), command.candidateRank())
                                    : item;
                        })
                .toList();
    }

    @Transactional
    public void delete(long memberId, long mealId, LocalDateTime now, long expectedVersion) {
        delete(memberId, mealId, now, expectedVersion, null);
    }

    @Transactional
    public void delete(
            long memberId,
            long mealId,
            LocalDateTime now,
            long expectedVersion,
            MealIdempotencyRequest idempotencyRequest) {
        Meal meal = findOwn(memberId, mealId);
        if (meal.isDeleted()) {
            idempotency.completeDelete(memberId, idempotencyRequest);
            return;
        }
        requireExpectedVersion(meal, expectedVersion);
        meal.delete(now);
        idempotency.completeDelete(memberId, idempotencyRequest);
    }

    private void requireExpectedVersion(Meal meal, long expectedVersion) {
        if (MealView.versionOf(meal) != expectedVersion) {
            throw new MealVersionConflictException(
                    MealView.versionOf(meal),
                    meal.isDeleted(),
                    meal.isDeleted() ? null : ChangedMeal.from(meal, photoLookup.photoOf(meal)));
        }
    }

    /** 다른 회원의 식사는 없는 식사와 같은 404로 숨긴다(docs/api/conventions.md 5장). */
    private Meal findOwn(long memberId, long mealId) {
        return repository
                .findOwnForUpdate(mealId, memberId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }
}

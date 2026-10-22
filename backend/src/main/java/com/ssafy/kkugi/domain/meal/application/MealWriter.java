package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.model.Meal;
import com.ssafy.kkugi.domain.meal.model.MealException;
import com.ssafy.kkugi.domain.meal.model.MealItem;
import com.ssafy.kkugi.domain.meal.model.MealRepository;
import com.ssafy.kkugi.domain.meal.model.MealType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 식사 저장의 짧은 쓰기 트랜잭션. 같은 UUID를 동시에 새로 만들면 유일 제약이, 있는 식사를 동시에 고치면 낙관적 잠금이 늦은 쪽을 실패시킨다. 이 트랜잭션이 롤백된 뒤
 * {@link MealCommandService}가 새 트랜잭션으로 이 메서드를 다시 부르고, 그때는 먼저 커밋된 식사를 보고 저장 순번으로 판단한다.
 */
@Component
@RequiredArgsConstructor
public class MealWriter {

    private final MealRepository repository;
    private final MealItemResolver itemResolver;

    /** 없으면 만들고, 있으면 저장 순번으로 처리한다. 규칙은 모델이 확인한다(ADR-0016). */
    @Transactional
    public MealSaveResult write(
            long memberId,
            String clientUuid,
            int clientRevision,
            LocalDateTime eatenAt,
            MealType mealType,
            List<MealItemCommand> commands,
            LocalDateTime now) {
        Meal existing = repository.findByClientUuid(clientUuid).orElse(null);
        if (existing != null) {
            if (existing.getMemberId() != memberId) {
                throw new MealException.ClientUuidConflict();
            }
            if (clientRevision <= existing.getClientRevision()) {
                // Catalog data may have changed since the original save. Compare the request
                // fields,
                // then return the stored snapshot without resolving the catalog again.
                if (clientRevision == existing.getClientRevision()
                        && !sameItems(existing.getItems(), commands)) {
                    throw new MealException.ClientRevisionConflict();
                }
                existing.resubmit(
                        memberId, clientRevision, eatenAt, mealType, existing.getItems(), now);
            } else {
                existing.resubmit(
                        memberId,
                        clientRevision,
                        eatenAt,
                        mealType,
                        itemResolver.resolve(commands),
                        now);
            }
            return new MealSaveResult(MealView.from(repository.saveAndFlush(existing)), false);
        }
        List<MealItem> items = itemResolver.resolve(commands);
        return new MealSaveResult(
                MealView.from(
                        repository.saveAndFlush(
                                Meal.record(
                                        clientUuid,
                                        memberId,
                                        clientRevision,
                                        eatenAt,
                                        mealType,
                                        items,
                                        now))),
                true);
    }

    private static boolean sameItems(List<MealItem> stored, List<MealItemCommand> commands) {
        if (stored.size() != commands.size()) {
            return false;
        }
        for (int index = 0; index < stored.size(); index++) {
            MealItem item = stored.get(index);
            MealItemCommand command = commands.get(index);
            if (command.foodId() == null) {
                if (item.isListed()
                        || !item.getFoodName()
                                .equals(MealItem.unlisted(command.foodName()).getFoodName())) {
                    return false;
                }
            } else if (!item.isListed()
                    || !Objects.equals(item.getFoodId(), command.foodId())
                    || item.getAmount().grams() != command.grams()) {
                return false;
            }
        }
        return true;
    }
}

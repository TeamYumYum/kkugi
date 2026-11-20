package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.event.MealChanged;
import com.ssafy.kkugi.domain.meal.event.MealRecorded;
import com.ssafy.kkugi.domain.meal.model.Food;
import com.ssafy.kkugi.domain.meal.model.FoodAmount;
import com.ssafy.kkugi.domain.meal.model.FoodRepository;
import com.ssafy.kkugi.domain.meal.model.Meal;
import com.ssafy.kkugi.domain.meal.model.MealException;
import com.ssafy.kkugi.domain.meal.model.MealItem;
import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognitionRepository;
import com.ssafy.kkugi.domain.meal.model.MealPhotoReference;
import com.ssafy.kkugi.domain.meal.model.MealRepository;
import com.ssafy.kkugi.domain.meal.model.MealType;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import com.ssafy.kkugi.global.event.DurableEventPublisher;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 식사 저장의 쓰기 트랜잭션. UUID와 사진 인식의 유일 제약은 경합을 막고 재시도는 바깥 서비스가 새 트랜잭션에서 수행한다. */
@Component
@RequiredArgsConstructor
public class MealWriter {

    private final MealRepository repository;
    private final MealPhotoRecognitionRepository photoRecognitionRepository;
    private final MealPhotoLookup photoLookup;
    private final FoodRepository foodRepository;
    private final DurableEventPublisher events;

    /**
     * 새 식사를 만들면 {@link MealRecorded}를, 더 높은 저장 순번으로 내용을 새로 쓰면 {@link MealChanged}를 발행한다. 같거나 낮은 순번의
     * 재전송과 예외로 끝나는 호출에는 발행하지 않는다.
     */
    @Transactional
    public MealSaveResult write(
            long memberId,
            String clientUuid,
            int clientRevision,
            LocalDateTime eatenAt,
            MealType mealType,
            Long photoRecognitionId,
            List<MealItemCommand> commands,
            LocalDateTime now,
            boolean fromLastMealCard) {
        Meal existing = repository.findByClientUuid(clientUuid).orElse(null);
        if (existing != null) {
            if (!existing.isOwnedBy(memberId)) {
                throw new MealException.ClientUuidConflict();
            }
            if (!Objects.equals(existing.getPhotoRecognitionId(), photoRecognitionId)) {
                throw new MealException.PhotoRecognitionConflict();
            }
            MealPhotoReference photo = photoLookup.referenceOf(existing);
            boolean replaced = clientRevision > existing.getClientRevision();
            if (!replaced) {
                if (clientRevision == existing.getClientRevision()
                        && !sameItems(existing.getItems(), commands)) {
                    throw new MealException.ClientRevisionConflict();
                }
                existing.resubmit(
                        memberId,
                        clientRevision,
                        eatenAt,
                        mealType,
                        existing.getItems(),
                        photo,
                        now);
            } else {
                existing.resubmit(
                        memberId,
                        clientRevision,
                        eatenAt,
                        mealType,
                        resolveItems(memberId, commands),
                        photo,
                        now);
            }
            Meal saved = repository.saveAndFlush(existing);
            if (replaced) {
                events.publish(new MealChanged(memberId, saved.getId()));
            }
            return result(saved, false);
        }
        List<MealItem> items = resolveItems(memberId, commands);
        Meal meal =
                Meal.record(
                        clientUuid,
                        memberId,
                        clientRevision,
                        eatenAt,
                        mealType,
                        items,
                        unusedPhoto(memberId, photoRecognitionId),
                        now,
                        fromLastMealCard);
        Meal saved = repository.saveAndFlush(meal);
        events.publish(new MealRecorded(memberId, saved.getId()));
        return result(saved, true);
    }

    /** 새 기록이나 높은 저장 순번에만 현재 음식 목록의 이름과 영양을 적용한다. 다른 회원의 개인 음식은 없는 음식과 같이 거절한다. */
    private List<MealItem> resolveItems(long memberId, List<MealItemCommand> commands) {
        Set<Long> foodIds =
                commands.stream()
                        .map(MealItemCommand::foodId)
                        .filter(Objects::nonNull)
                        .collect(Collectors.toSet());
        Map<Long, Food> foods =
                foodIds.isEmpty()
                        ? Map.of()
                        : foodRepository.findUsableByIdIn(foodIds, memberId).stream()
                                .collect(Collectors.toMap(Food::getId, Function.identity()));
        if (foods.size() != foodIds.size()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "음식 목록에서 제공하지 않는 음식 ID다");
        }
        return commands.stream()
                .map(
                        command -> {
                            MealItem item =
                                    command.foodId() == null
                                            ? MealItem.unlisted(command.foodName())
                                            : MealItem.ofFood(
                                                    command.foodId(),
                                                    foods.get(command.foodId()).getName(),
                                                    foods.get(command.foodId())
                                                            .getNutritionPer100g(),
                                                    new FoodAmount(command.grams()));
                            return command.isFromCandidate()
                                    ? item.fromCandidate(
                                            command.candidateRegionNo(), command.candidateRank())
                                    : item;
                        })
                .toList();
    }

    private static boolean sameItems(List<MealItem> stored, List<MealItemCommand> commands) {
        if (stored.size() != commands.size()) {
            return false;
        }
        for (int index = 0; index < stored.size(); index++) {
            MealItem item = stored.get(index);
            MealItemCommand command = commands.get(index);
            if (!Objects.equals(item.getCandidateRegionNo(), command.candidateRegionNo())
                    || !Objects.equals(item.getCandidateRank(), command.candidateRank())) {
                return false;
            }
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

    /** 다른 회원의 사진 인식과 없는 ID는 같은 400으로 숨기고, 이미 사용한 인식은 409로 거절한다. */
    private MealPhotoReference unusedPhoto(long memberId, Long photoRecognitionId) {
        if (photoRecognitionId == null) {
            return null;
        }
        MealPhotoReference photo =
                photoRecognitionRepository
                        .findByIdAndMemberId(photoRecognitionId, memberId)
                        .map(MealPhotoReference::of)
                        .orElseThrow(
                                () ->
                                        new BusinessException(
                                                ErrorCode.INVALID_INPUT, "회원의 사진 인식이 아니다"));
        if (repository.existsByPhotoRecognitionId(photoRecognitionId)) {
            throw new MealException.PhotoRecognitionConflict();
        }
        return photo;
    }

    private MealSaveResult result(Meal meal, boolean created) {
        return new MealSaveResult(
                MealView.from(meal, photoLookup.photoOf(meal)), created, meal.getCreatedAt());
    }
}

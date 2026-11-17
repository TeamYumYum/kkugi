package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.model.MealType;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 식사를 저장하는 명령. 사진으로 기록한 식사면 사진 인식 ID가 있다.
 *
 * @param memberId 토큰의 회원
 * @param clientUuid 폰이 저장 화면을 열 때 만든 식사 ID
 * @param clientRevision 같은 화면에서 보낸 내용이 바뀔 때마다 오르는 저장 순번
 * @param eatenAt 식사한 시각. 오프셋이 있는 시각이며 한국 시간으로 바꿔 판단한다
 * @param mealType 식사 구분
 * @param photoRecognitionId 사진 식사가 가리킬 그 회원의 사진 인식. 사진 없는 식사면 없다
 * @param items 음식 항목. 비어 있으면 {@code MEAL_ITEM_REQUIRED}다
 */
public record MealSaveCommand(
        long memberId,
        String clientUuid,
        int clientRevision,
        OffsetDateTime eatenAt,
        MealType mealType,
        Long photoRecognitionId,
        List<MealItemCommand> items,
        boolean fromLastMealCard) {

    public MealSaveCommand(
            long memberId,
            String clientUuid,
            int clientRevision,
            OffsetDateTime eatenAt,
            MealType mealType,
            Long photoRecognitionId,
            List<MealItemCommand> items) {
        this(
                memberId,
                clientUuid,
                clientRevision,
                eatenAt,
                mealType,
                photoRecognitionId,
                items,
                false);
    }

    public MealSaveCommand(
            long memberId,
            String clientUuid,
            int clientRevision,
            OffsetDateTime eatenAt,
            MealType mealType,
            List<MealItemCommand> items) {
        this(memberId, clientUuid, clientRevision, eatenAt, mealType, null, items);
    }
}

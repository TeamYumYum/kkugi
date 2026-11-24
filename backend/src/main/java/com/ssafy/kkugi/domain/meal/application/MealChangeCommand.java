package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.model.MealType;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 오늘 식사를 고치는 명령. 고칠 수 있는 내용 전체를 담고, 항목 목록은 통째로 바뀐다(docs/design/models/meal.md 2.2).
 *
 * @param memberId 토큰의 회원
 * @param mealId 고칠 식사의 서버 ID
 * @param eatenAt 식사한 시각. 오프셋이 있는 시각이며 한국 시간으로 바꿔 판단한다
 * @param mealType 식사 구분
 * @param items 음식 목록의 ID와 양 또는 직접 입력한 이름. 비어 있으면 {@code MEAL_ITEM_REQUIRED}다
 * @param expectedVersion 클라이언트가 마지막으로 본 행 버전({@code If-Match})
 */
public record MealChangeCommand(
        long memberId,
        long mealId,
        OffsetDateTime eatenAt,
        MealType mealType,
        List<MealItemCommand> items,
        long expectedVersion) {}

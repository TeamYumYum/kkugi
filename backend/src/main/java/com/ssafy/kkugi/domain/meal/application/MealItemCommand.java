package com.ssafy.kkugi.domain.meal.application;

/**
 * 식사 항목 하나의 입력. 음식 ID가 있으면 음식 목록의 음식이고 양이 필요하다. 없으면 이름만 받는 음식 목록에 없는 음식이다(Q-MEAL-07).
 *
 * @param candidateRank 사진 식사에서 이 항목이 온 인식 후보의 순번. 후보에 없던 음식을 더했으면 없다
 * @param foodId 음식 목록의 음식 ID
 * @param grams 음식 목록 음식의 양(그램). 목록에 없는 음식이면 쓰지 않는다
 * @param foodName 음식 목록에 없는 음식의 이름. 음식 ID가 있으면 쓰지 않는다
 */
public record MealItemCommand(Integer candidateRank, Long foodId, Integer grams, String foodName) {

    public MealItemCommand(Long foodId, Integer grams, String foodName) {
        this(null, foodId, grams, foodName);
    }

    public static MealItemCommand unlisted(String foodName) {
        return new MealItemCommand(null, null, null, foodName);
    }
}

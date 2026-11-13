package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;

/**
 * 식사 항목 하나의 입력. 음식 ID가 있으면 음식 목록의 음식이고 양이 필요하다. 없으면 이름만 받는 음식 목록에 없는 음식이다(Q-MEAL-07).
 *
 * @param candidateRegionNo 사진 식사에서 이 항목이 온 인식 후보의 영역 번호. 순번과 함께 있거나 함께 없다
 * @param candidateRank 사진 식사에서 이 항목이 온 인식 후보의 영역 안 순번. 후보에 없던 음식을 더했으면 없다
 * @param foodId 음식 목록의 음식 ID
 * @param grams 음식 목록 음식의 양(그램). 목록에 없는 음식이면 쓰지 않는다
 * @param foodName 음식 목록에 없는 음식의 이름. 음식 ID가 있으면 쓰지 않는다
 */
public record MealItemCommand(
        Integer candidateRegionNo,
        Integer candidateRank,
        Long foodId,
        Integer grams,
        String foodName) {

    public MealItemCommand {
        if ((candidateRegionNo == null) != (candidateRank == null)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "인식 후보의 영역 번호와 순번은 함께 보내야 한다");
        }
    }

    public MealItemCommand(Long foodId, Integer grams, String foodName) {
        this(null, null, foodId, grams, foodName);
    }

    public static MealItemCommand unlisted(String foodName) {
        return new MealItemCommand(null, null, null, null, foodName);
    }

    /** 인식 후보에서 온 항목인지. 영역 번호와 순번이 짝인지는 요청을 받을 때 확인한다. */
    boolean isFromCandidate() {
        return candidateRank != null;
    }
}

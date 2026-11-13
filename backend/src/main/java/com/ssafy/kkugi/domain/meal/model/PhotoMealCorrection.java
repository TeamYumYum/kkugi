package com.ssafy.kkugi.domain.meal.model;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * 사진 식사의 수정 여부(모델 1.1·3장, REQ-MEAL-04, Q-MEAL-17). 사진 인식의 영역과 식사의 지금 항목으로 계산하며 저장하지 않는다. 그래서 저장 뒤에
 * 고친 값도 바로 반영된다(Q-MEAL-11).
 *
 * <p>음식만 본다. 영역마다 그 영역에서 온 항목이 하나 있고 그 음식이 영역의 순위 1 후보와 같으면 고치지 않은 것이다. 2·3순위를 골랐거나, 다른 음식으로 바꿨거나,
 * 영역을 뺐거나, 후보에 없는 음식을 더했으면 고친 것이다. 양만 다르면 고치지 않은 것이다(S15P31E101-660).
 */
public final class PhotoMealCorrection {

    private PhotoMealCorrection() {}

    /**
     * @param regions 인식에 성공한 사진 인식의 영역. 비어 있으면 인식에 실패한 것이라 판단하지 않는다
     * @param items 식사의 지금 항목
     */
    public static boolean isCorrected(List<RecognitionRegion> regions, List<MealItem> items) {
        if (regions.isEmpty()) {
            throw new IllegalArgumentException("인식에 성공한 사진 인식만 수정 여부를 판단한다");
        }
        Map<Integer, RecognitionRegion> byNo =
                regions.stream()
                        .collect(
                                Collectors.toMap(RecognitionRegion::regionNo, Function.identity()));
        Set<Integer> kept = new HashSet<>();
        for (MealItem item : items) {
            if (!item.isFromCandidate()) {
                return true;
            }
            RecognitionRegion region = byNo.get(item.getCandidateRegionNo());
            if (region == null || !kept.add(region.regionNo()) || !isSameFood(region.top(), item)) {
                return true;
            }
        }
        return kept.size() != regions.size();
    }

    /** 후보가 음식 목록의 음식이면 음식 ID로, 목록에 없는 음식이면 목록 여부와 이름으로 같은 음식인지 본다. */
    private static boolean isSameFood(RecognitionCandidate candidate, MealItem item) {
        if (candidate.isListed()) {
            return Objects.equals(candidate.getFoodId(), item.getFoodId());
        }
        return !item.isListed() && candidate.getFoodName().strip().equals(item.getFoodName());
    }
}

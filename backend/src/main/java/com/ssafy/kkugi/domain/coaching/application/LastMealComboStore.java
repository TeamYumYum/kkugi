package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.*;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

/** 부모 저장 트랜잭션에 참여하여 항목의 부분 저장을 막는다(S15P31E101-583). */
@Service
@RequiredArgsConstructor
public class LastMealComboStore {
    private final LastMealRecommendationItemRepository items;

    @Transactional(propagation = Propagation.MANDATORY)
    public void save(Long recommendationId, int refreshNo, LastMealCombo combo) {
        for (int seq = 0; seq < combo.foods().size(); seq++)
            items.save(
                    new LastMealRecommendationItem(
                            recommendationId, refreshNo, seq, combo.foods().get(seq)));
    }

    @Transactional(readOnly = true)
    public Map<Integer, List<LastMealItem>> find(Long recommendationId) {
        var result = new HashMap<Integer, List<LastMealItem>>();
        for (var item : items.findByRecommendationIdOrderByRefreshNoAscSeqAsc(recommendationId))
            result.computeIfAbsent(item.getRefreshNo(), ignored -> new ArrayList<>())
                    .add(item.snapshot("서버가 계산한 음식 조합이에요"));
        return result;
    }
}

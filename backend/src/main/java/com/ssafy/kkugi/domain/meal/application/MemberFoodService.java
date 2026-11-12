package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.model.Food;
import com.ssafy.kkugi.domain.meal.model.FoodRepository;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 회원 개인 음식의 생성과 숨기기(S15P31E101-656). 규칙은 {@link Food}가 지킨다. */
@Service
@RequiredArgsConstructor
public class MemberFoodService {

    private final FoodRepository foodRepository;

    /**
     * 같은 회원이 같은 생성 ID로 다시 보내면 이미 만든 음식을 돌려준다. 내용은 비교하지 않는다. 입력을 바꾸면 폰이 새 생성 ID를 쓴다. 다른 회원이 쓴 생성 ID는
     * 충돌이다. 같은 생성 ID의 첫 요청이 동시에 와서 한쪽이 유일 제약에 걸리면 먼저 저장된 음식을 다시 읽어 재전송처럼 돌려준다(리뷰 U3).
     *
     * <p>유일 제약 위반을 이 메서드 안에서 받으려면 저장이 스스로 커밋해야 하므로 메서드에 트랜잭션을 두지 않는다. 조회와 저장은 저장소의 각 트랜잭션에서 한 번씩만
     * 쓴다.
     */
    public Created create(
            long memberId,
            UUID clientUuid,
            String name,
            Integer servingGrams,
            Integer kcal,
            BigDecimal carbohydrateG,
            BigDecimal proteinG,
            BigDecimal fatG) {
        Food food =
                Food.memberOwned(
                        memberId,
                        clientUuid,
                        name,
                        servingGrams,
                        kcal,
                        carbohydrateG,
                        proteinG,
                        fatG);
        Created existing = existing(memberId, food.getSourceId());
        if (existing != null) {
            return existing;
        }
        try {
            return new Created(FoodSearchResult.Item.of(foodRepository.save(food), memberId), true);
        } catch (DataIntegrityViolationException e) {
            Created raced = existing(memberId, food.getSourceId());
            if (raced == null) {
                throw e;
            }
            return raced;
        }
    }

    private Created existing(long memberId, String sourceId) {
        Food found = foodRepository.findBySourceId(sourceId).orElse(null);
        if (found == null) {
            return null;
        }
        if (!found.isOwnedBy(memberId)) {
            throw new BusinessException(ErrorCode.CONFLICT, "다른 회원이 쓴 생성 ID다");
        }
        return new Created(FoodSearchResult.Item.of(found, memberId), false);
    }

    /** 자기 개인 음식만 숨긴다. 공용 음식, 다른 회원의 음식, 없는 ID는 모두 찾을 수 없다고 응답한다. */
    @Transactional
    public void hide(long memberId, long foodId) {
        foodRepository
                .findById(foodId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND, "음식을 찾을 수 없다"))
                .hideBy(memberId);
    }

    /**
     * @param created 이번 요청으로 새로 만들었는지. 재전송이면 false
     */
    public record Created(FoodSearchResult.Item food, boolean created) {}
}

package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.model.FoodRepository;
import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognitionRepository;
import com.ssafy.kkugi.domain.meal.model.MealRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 탈퇴한 회원의 Meal 데이터를 정리하는 한 번짜리 트랜잭션(REQ-NF-09, Q-NF-04). 사진 인식과 사진 식사(지운 식사, 인식 실패 사진 식사 포함)는 회원
 * ID만 지워 비식별화하고, 사진 없는 식사(지운 식사 포함)는 항목과 함께 지운다. 개인 음식은 제공을 멈추고 소유 회원을 지운다(S15P31E101-656).
 *
 * <p>탈퇴 이벤트는 탈퇴 트랜잭션이 커밋된 뒤에 오는데, 그 시점에도 끝난 트랜잭션이 스레드에 남아 있어 참여하면 저장되지 않는다. 그래서 항상 새 트랜잭션을 연다. 다섯
 * 문장을 한 트랜잭션에서 실행하므로 중간에 실패하면 모두 되돌아간다. 모든 문장이 회원 ID 조건이라 다시 실행하면 대상이 없다.
 *
 * <p>탈퇴 커밋 전에 시작한 쓰기가 이 트랜잭션보다 늦게 커밋되면 회원 ID가 붙은 새 행이 남을 수 있다. 알려진 한계이며 매일 도는 {@link
 * MealWithdrawalCleanupScheduler}가 처리한다(모델 문서 7장, S15P31E101-290).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MealWithdrawalWriter {

    private final MealRepository mealRepository;
    private final MealPhotoRecognitionRepository recognitionRepository;
    private final FoodRepository foodRepository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void forget(long memberId) {
        int recognitions = recognitionRepository.clearMemberId(memberId);
        int photoMeals = mealRepository.clearMemberIdOfPhotoMeals(memberId);
        int items = mealRepository.deleteItemsOfMealsWithoutPhoto(memberId);
        int meals = mealRepository.deleteMealsWithoutPhoto(memberId);
        int foods = foodRepository.forgetOwner(memberId);
        log.info(
                "탈퇴한 회원의 식사 데이터를 정리했다. memberId={}, 비식별화한 사진 인식={}, 비식별화한 사진 식사={}, 지운 식사={}, 지운 항목={}, 정리한 개인 음식={}",
                memberId,
                recognitions,
                photoMeals,
                meals,
                items,
                foods);
    }
}

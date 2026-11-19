package com.ssafy.kkugi.domain.meal.event;

/**
 * 새 식사를 서버에 처음 저장했다(ADR-0008). 같은 UUID 재전송과 저장에 실패한 요청에는 발행하지 않는다. 저장 트랜잭션이 커밋된 뒤에만 구독자에게 전달된다.
 *
 * @param mealId 저장된 식사의 서버 ID
 */
public record MealRecorded(Long memberId, Long mealId) {}

package com.ssafy.kkugi.domain.meal.event;

/**
 * 저장된 식사의 음식 목록이나 내용이 바뀌었다(ADR-0008). 식사 수정과, 같은 UUID에 더 높은 저장 순번이 와서 내용을 새로 쓴 재전송에 발행한다. 같거나 낮은
 * 순번의 재전송과 삭제에는 발행하지 않는다. 변경 트랜잭션이 커밋된 뒤에만 구독자에게 전달된다.
 *
 * @param mealId 바뀐 식사의 서버 ID
 */
public record MealChanged(Long memberId, Long mealId) {}

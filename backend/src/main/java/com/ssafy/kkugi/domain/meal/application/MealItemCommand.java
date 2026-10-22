package com.ssafy.kkugi.domain.meal.application;

/**
 * 요청 DTO에서 형식을 검증한 식사 항목 입력. 음식 목록의 음식은 {@code foodId}와 {@code grams}만, 목록에 없는 음식은 {@code
 * foodName}만 담는다.
 *
 * @param foodId 음식 목록의 음식 ID
 * @param grams 양(그램). 음식 목록의 음식에만 둔다
 * @param foodName 음식 목록에 없는 음식의 이름
 */
public record MealItemCommand(Long foodId, Integer grams, String foodName) {}

package com.ssafy.kkugi.domain.meal.application;

import java.util.List;

/**
 * 검수 목록의 한 페이지(API 규약 4장 목록 형식).
 *
 * @param items 이 페이지의 쌍. 식사한 시각의 최신순, 같은 시각은 사진 인식 ID의 역순이다
 * @param page 페이지 번호. 0부터
 * @param size 페이지 크기
 * @param totalElements 조건에 맞는 쌍 전체 수
 */
public record CorrectionPairPage(
        List<CorrectionPairView> items, int page, int size, long totalElements) {}

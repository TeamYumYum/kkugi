package com.ssafy.kkugi.domain.meal.application;

/**
 * 검수할 쌍의 사진. 위치 정보(GPS)를 지운 바이트다(docs/design/models/meal.md 6장).
 *
 * @param content 사진 바이트. 돌려받은 쪽이 가진 복사본이다
 * @param mediaType 응답 Content-Type으로 쓸 미디어 타입. {@code image/jpeg}, {@code image/png}, {@code
 *     image/webp}
 */
public record CorrectionPairPhoto(byte[] content, String mediaType) {}

package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognition;

/**
 * 회원의 사진 인식과 그 사진을 읽을 주소(S15P31E101-387).
 *
 * @param photoUrl 사진을 읽는 주소. S3로 옮기기 전에 저장된 사진이면 없다
 * @param created 이번 요청이 사진 인식을 새로 만들었는지. 조회와 같은 요청 식별 값의 다시 보내기는 false다(S15P31E101-719)
 */
public record PhotoRecognitionResult(
        MealPhotoRecognition recognition, String photoUrl, boolean created) {}

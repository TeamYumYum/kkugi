package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognition;

/**
 * 회원의 사진 인식과 그 사진을 읽을 주소(S15P31E101-387).
 *
 * @param photoUrl 사진을 읽는 주소. S3로 옮기기 전에 저장된 사진이면 없다
 */
public record PhotoRecognitionResult(MealPhotoRecognition recognition, String photoUrl) {}

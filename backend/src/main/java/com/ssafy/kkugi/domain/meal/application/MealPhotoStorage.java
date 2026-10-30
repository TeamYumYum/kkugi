package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.model.PhotoFormat;
import com.ssafy.kkugi.global.error.BusinessException;

/**
 * 식사 사진 바이트를 두는 저장소 포트(REQ-MEAL-12, S15P31E101-387). 사진 인식 유스케이스가 소유하고, 구현은 공통 {@code
 * infrastructure/storage}가 S3 비공개 경로나 로컬 파일로 한다. 업로드는 서버가 직접 하고, 회원과 관리자는 {@link #readUrl}이 준 주소로
 * 사진을 직접 받는다.
 */
public interface MealPhotoStorage {

    /**
     * 촬영 위치(GPS)를 지운 사진을 키 자리에 저장한다.
     *
     * @throws BusinessException 저장하지 못하면 {@code MEAL_PHOTO_STORAGE_UNAVAILABLE}
     */
    void store(String key, byte[] content, PhotoFormat format);

    /** 키의 사진을 정해진 시간 동안 읽을 수 있는 주소. 서명만 하고 저장소를 부르지 않는다. */
    String readUrl(String key);
}

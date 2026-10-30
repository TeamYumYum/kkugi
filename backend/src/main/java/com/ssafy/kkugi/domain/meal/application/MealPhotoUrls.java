package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.model.MealPhoto;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 사진을 읽을 주소를 만든다(REQ-MEAL-12, S15P31E101-387). 회원이나 관리자가 그 사진을 볼 수 있다고 확인한 응답에서만 부른다. 주소를 가진 사람은 유효
 * 시간 동안 사진을 읽을 수 있기 때문이다.
 */
@Component
@RequiredArgsConstructor
public class MealPhotoUrls {

    private final MealPhotoStorage storage;

    /** 사진의 읽기 주소. S3로 옮기기 전에 저장된 사진이면 없다(S15P31E101-390). */
    public String of(MealPhoto photo) {
        String key = photo.getObjectKey();
        return key == null ? null : storage.readUrl(key);
    }
}

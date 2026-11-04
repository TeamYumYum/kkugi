package com.ssafy.kkugi.domain.workout.model;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/** 운동 부위. 부위 필터의 선택지와 같고 이 7개 밖의 값은 없다. 유산소는 헬스장 유산소 기구다(docs/design/models/workout.md 1.2). */
@Getter
@RequiredArgsConstructor
public enum BodyPart {
    LOWER_BODY("하체"),
    BACK("등"),
    CHEST("가슴"),
    SHOULDER("어깨"),
    ARM("팔"),
    CORE("코어"),
    CARDIO("유산소");

    private final String koreanName;
}

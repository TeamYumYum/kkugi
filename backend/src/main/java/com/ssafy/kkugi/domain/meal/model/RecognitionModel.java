package com.ssafy.kkugi.domain.meal.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

/**
 * 인식에 쓴 모델(모델 1.2 인식 모델, REQ-ADMIN-16). 인식에 성공한 결과에만 있다. 값은 인식 서버가 알려 준 그대로다.
 *
 * @param name 등록 모델 이름
 * @param version 레지스트리 버전
 * @param stage 레지스트리 stage. 없을 수 있다
 */
@Embeddable
public record RecognitionModel(
        @Column(name = "model_name", length = RecognitionModel.NAME_MAX_LENGTH) String name,
        @Column(name = "model_version", length = RecognitionModel.LABEL_MAX_LENGTH) String version,
        @Column(name = "model_stage", length = RecognitionModel.LABEL_MAX_LENGTH) String stage) {

    static final int NAME_MAX_LENGTH = 100;
    static final int LABEL_MAX_LENGTH = 50;

    /** 인식 서버의 응답에서 온 값이라, 어기면 계약 위반으로 보고 {@link IllegalArgumentException}을 던진다. */
    public RecognitionModel {
        require(name, NAME_MAX_LENGTH, "모델 이름");
        require(version, LABEL_MAX_LENGTH, "모델 버전");
        if (stage != null && stage.isBlank()) {
            stage = null;
        }
        if (stage != null && stage.length() > LABEL_MAX_LENGTH) {
            throw new IllegalArgumentException("모델 stage는 " + LABEL_MAX_LENGTH + "자 이하여야 한다");
        }
    }

    private static void require(String value, int maxLength, String label) {
        if (value == null || value.isBlank() || value.length() > maxLength) {
            throw new IllegalArgumentException(label + "은(는) 1자 이상 " + maxLength + "자 이하여야 한다");
        }
    }
}

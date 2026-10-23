package com.ssafy.kkugi.domain.meal.model;

import java.util.Objects;

/**
 * 사진 식사가 가리킬 사진 인식(모델 3장). 조율하는 쪽이 사진 인식을 읽어 식사 기록에 넘기고, 식사 기록이 회원과 후보 순번을 확인한다.
 *
 * @param recognitionId 사진 인식 ID
 * @param memberId 사진 인식을 만든 회원
 * @param candidateCount 인식 후보 수. 인식에 실패했으면 0이다
 */
public record MealPhotoReference(long recognitionId, long memberId, int candidateCount) {

    public static MealPhotoReference of(MealPhotoRecognition recognition) {
        Objects.requireNonNull(recognition, "recognition");
        return new MealPhotoReference(
                recognition.getId(), recognition.getMemberId(), recognition.getCandidates().size());
    }
}

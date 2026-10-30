package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.model.MealItem;
import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognition;
import com.ssafy.kkugi.domain.meal.model.PhotoMealCorrection;
import com.ssafy.kkugi.domain.meal.model.RecognitionCandidate;
import com.ssafy.kkugi.domain.meal.model.RecognitionStatus;
import java.util.List;

/**
 * 사진 식사의 사진과 원본 인식(REQ-MEAL-04·08·12). 원본 인식은 사진 인식에 보관한 값 그대로이고, 수정 여부는 지금 항목으로 계산한다.
 *
 * @param candidates 모델이 인식한 원본 후보. 인식에 실패했으면 비어 있다
 * @param corrected 회원이 인식 결과의 음식을 고쳤는지. 인식에 실패한 사진이면 판단하지 않아 없다(Q-MEAL-18)
 * @param photoUrl 사진을 읽을 주소. S3로 옮기기 전에 저장된 사진이면 없다(S15P31E101-387)
 */
public record MealPhotoView(
        long recognitionId,
        RecognitionStatus status,
        List<RecognitionCandidate> candidates,
        Boolean corrected,
        String photoUrl) {

    static MealPhotoView of(
            MealPhotoRecognition recognition, List<MealItem> items, String photoUrl) {
        List<RecognitionCandidate> candidates = recognition.getCandidates();
        Boolean corrected =
                recognition.isRecognized()
                        ? PhotoMealCorrection.isCorrected(candidates, items)
                        : null;
        return new MealPhotoView(
                recognition.getId(), recognition.getStatus(), candidates, corrected, photoUrl);
    }
}

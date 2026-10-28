package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.model.MealPhoto;
import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognition;
import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognitionRepository;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 식사 사진 인식(REQ-MEAL-01·02·12). 회원의 사진을 인식하고 사진과 결과를 보관하며, 회원은 자기 사진 인식과 사진만 다시 읽는다(REQ-NF-02).
 *
 * <p>인식에 실패하거나 정한 시간 안에 끝나지 않아도 사진은 실패한 사진 인식으로 남는다. 회원은 음식을 검색해 기록하고, 그 식사가 이 사진 인식을
 * 가리킨다(Q-MEAL-18, S15P31E101-175).
 */
@Service
@RequiredArgsConstructor
public class MealPhotoRecognitionService {

    private final FoodPhotoRecognizer recognizer;
    private final MealPhotoRecognitionWriter writer;
    private final MealPhotoRecognitionRepository repository;

    /**
     * 사진을 인식하고 사진과 결과를 저장한다. 사진 검사와 촬영 위치(GPS) 제거는 인식 서버를 부르기 전에 하고, 인식 서버 호출은 트랜잭션 밖에서 한다(플랜 D12,
     * S15P31E101-328). 인식 서버와 저장소는 GPS를 지운 바이트를 받는다.
     *
     * @throws BusinessException 사진이 비었으면 {@code INVALID_INPUT}, 10MiB를 넘으면 {@code
     *     CONTENT_TOO_LARGE}, JPEG·PNG·WebP가 아니거나 구조를 읽을 수 없으면 {@code UNSUPPORTED_MEDIA_TYPE}
     */
    public MealPhotoRecognition recognize(long memberId, byte[] content) {
        MealPhoto photo = MealPhoto.of(content);
        FoodPhotoRecognizer.Result result =
                recognizer.recognize(photo.getContent(), photo.getFormat());
        return writer.record(memberId, photo, result);
    }

    /**
     * 회원의 사진 인식을 후보와 함께 읽는다.
     *
     * @throws BusinessException 없거나 다른 회원의 것이면 {@code NOT_FOUND}. 존재를 드러내지 않는다(API 규약 5장)
     */
    @Transactional(readOnly = true)
    public MealPhotoRecognition get(long memberId, long recognitionId) {
        return repository
                .findByIdAndMemberId(recognitionId, memberId)
                .orElseThrow(MealPhotoRecognitionService::notFound);
    }

    /**
     * 회원의 사진 인식에 붙은 사진을 읽는다.
     *
     * @throws BusinessException 없거나 다른 회원의 것이면 {@code NOT_FOUND}
     */
    @Transactional(readOnly = true)
    public MealPhoto photo(long memberId, long recognitionId) {
        return repository
                .findPhotoByIdAndMemberId(recognitionId, memberId)
                .orElseThrow(MealPhotoRecognitionService::notFound);
    }

    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.NOT_FOUND, "사진 인식을 찾을 수 없다");
    }
}

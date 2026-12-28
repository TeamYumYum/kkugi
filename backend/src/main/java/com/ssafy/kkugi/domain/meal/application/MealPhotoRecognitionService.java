package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.model.MealPhoto;
import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognition;
import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognitionRepository;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 식사 사진 인식(REQ-MEAL-01·02·12). 회원의 사진을 인식하고 사진과 결과를 보관하며, 회원은 자기 사진 인식과 사진만 다시 읽는다(REQ-NF-02).
 *
 * <p>사진 바이트는 저장소(S3)에 두고 사진 인식에는 객체 키만 남긴다. 회원은 응답의 주소로 저장소에서 사진을 직접 받는다(S15P31E101-387).
 *
 * <p>인식에 실패하거나 정한 시간 안에 끝나지 않아도 사진은 실패한 사진 인식으로 남는다. 회원은 음식을 검색해 기록하고, 그 식사가 이 사진 인식을
 * 가리킨다(Q-MEAL-18, S15P31E101-175).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class MealPhotoRecognitionService {

    private final FoodPhotoRecognizer recognizer;
    private final MealPhotoRecognitionWriter writer;
    private final MealPhotoRecognitionRepository repository;
    private final MealPhotoStorage storage;
    private final MealPhotoUrls photoUrls;
    private final PhotoRecognitionClaims claims;

    /**
     * 사진을 인식하고 사진과 결과를 저장한다. 사진 검사와 촬영 위치(GPS) 제거, 저장소 저장, 인식 서버 호출을 이 차례로 트랜잭션 밖에서 하고 결과만 트랜잭션으로
     * 기록한다(플랜 D12, S15P31E101-328·387). 저장소와 인식 서버는 GPS를 지운 바이트를 받는다. 저장소에 쓰지 못하면 인식 서버를 부르지 않고
     * 아무것도 기록하지 않는다. 기록이 실패하면 저장소의 사진은 어디에서도 가리키지 않은 채 남는다.
     *
     * <p>요청 식별 값이 있으면 사진을 검사하기 전에 그 값의 사진 인식을 찾는다. 같은 회원의 것이면 저장소와 인식 서버를 부르지 않고 그 사진 인식을
     * 돌려준다(S15P31E101-719). 같은 값의 첫 요청이 동시에 오면 실행권({@link PhotoRecognitionClaims})을 잡은 요청만 저장소와 인식
     * 서버를 부르고, 나머지는 그 요청이 끝난 뒤 기록된 사진 인식을 돌려준다. 실행권 없이 진행해 기록이 유일 제약에 걸리면 먼저 기록된 사진 인식을 다시 읽어 돌려준다.
     *
     * @param clientUuid 폰이 사진마다 만든 요청 식별 값. 없으면 보낼 때마다 새 사진 인식이다
     * @throws BusinessException 다른 회원이 쓴 요청 식별 값이면 {@code CONFLICT}, 사진이 비었으면 {@code
     *     INVALID_INPUT}, 10MiB를 넘으면 {@code CONTENT_TOO_LARGE}, JPEG·PNG·WebP가 아니거나 구조를 읽을 수 없으면
     *     {@code UNSUPPORTED_MEDIA_TYPE}, 저장소에 쓰지 못하면 {@code MEAL_PHOTO_STORAGE_UNAVAILABLE}
     */
    public PhotoRecognitionResult recognize(long memberId, UUID clientUuid, byte[] content) {
        if (clientUuid == null) {
            return recognizeNew(memberId, null, content);
        }
        PhotoRecognitionResult existing = existing(memberId, clientUuid);
        if (existing != null) {
            return existing;
        }
        try (PhotoRecognitionClaims.Claim claim = claims.acquire(clientUuid)) {
            // 조회와 실행권 사이에, 또는 기다리는 동안 앞 요청이 기록했을 수 있다
            PhotoRecognitionResult recorded = existing(memberId, clientUuid);
            return recorded != null ? recorded : recognizeNew(memberId, clientUuid, content);
        }
    }

    private PhotoRecognitionResult recognizeNew(long memberId, UUID clientUuid, byte[] content) {
        MealPhoto photo = MealPhoto.of(content);
        storage.store(photo.getObjectKey(), photo.getContent(), photo.getFormat());
        FoodPhotoRecognizer.Result result =
                recognizer.recognize(photo.getContent(), photo.getFormat());
        MealPhotoRecognition recognition;
        try {
            recognition = writer.record(memberId, clientUuid, photo, result);
        } catch (DataIntegrityViolationException e) {
            // 저장소의 사진은 이미 올라갔고 어디에서도 가리키지 않는다. 다시 읽기가 실패해도 정리할 수 있게 키를 먼저 남긴다(플랜 D3)
            log.warn("사진 인식을 기록하지 못해 저장소 사진이 남았다. key={}", photo.getObjectKey());
            PhotoRecognitionResult raced =
                    clientUuid == null ? null : existing(memberId, clientUuid);
            if (raced == null) {
                throw e;
            }
            return raced;
        } catch (RuntimeException e) {
            log.warn("사진 인식을 기록하지 못해 저장소 사진이 남았다. key={}", photo.getObjectKey());
            throw e;
        }
        return new PhotoRecognitionResult(recognition, photoUrls.of(photo), true);
    }

    /**
     * 요청 식별 값으로 이미 만든 사진 인식. 없으면 null이다.
     *
     * @throws BusinessException 다른 회원(탈퇴로 회원 ID가 지워진 경우 포함)이 쓴 값이면 {@code CONFLICT}
     */
    private PhotoRecognitionResult existing(long memberId, UUID clientUuid) {
        MealPhotoRecognition found =
                repository.findByClientUuid(clientUuid.toString()).orElse(null);
        if (found == null) {
            return null;
        }
        if (!found.isOwnedBy(memberId)) {
            throw new BusinessException(ErrorCode.CONFLICT, "다른 회원이 쓴 요청 식별 값이다");
        }
        return new PhotoRecognitionResult(found, photoUrls.of(found.getPhoto()), false);
    }

    /**
     * 회원의 사진 인식을 후보와 함께 읽는다.
     *
     * @throws BusinessException 없거나 다른 회원의 것이면 {@code NOT_FOUND}. 존재를 드러내지 않는다(API 규약 5장)
     */
    @Transactional(readOnly = true)
    public PhotoRecognitionResult get(long memberId, long recognitionId) {
        MealPhotoRecognition recognition =
                repository
                        .findByIdAndMemberId(recognitionId, memberId)
                        .orElseThrow(MealPhotoRecognitionService::notFound);
        return new PhotoRecognitionResult(recognition, photoUrls.of(recognition.getPhoto()), false);
    }

    private static BusinessException notFound() {
        return new BusinessException(ErrorCode.NOT_FOUND, "사진 인식을 찾을 수 없다");
    }
}

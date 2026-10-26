package com.ssafy.kkugi.domain.admin.application;

import com.ssafy.kkugi.domain.admin.model.CorrectionReviewRepository;
import com.ssafy.kkugi.domain.meal.application.CorrectionPairFilter;
import com.ssafy.kkugi.domain.meal.application.CorrectionPairPage;
import com.ssafy.kkugi.domain.meal.application.CorrectionPairPhoto;
import com.ssafy.kkugi.domain.meal.application.MealCorrectionPairQueryService;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 관리자 검수 대상 조회(REQ-ADMIN-03·04·07, docs/design/models/admin.md 3장). 쌍은 Meal이 주인이므로 Meal 공개 조회로 읽고,
 * 검수 결과는 이 컨텍스트에서 읽어 합친다. ADMIN 역할은 컨트롤러가 확인한다.
 */
@Service
@RequiredArgsConstructor
public class CorrectionPairQueryService {

    private final MealCorrectionPairQueryService mealPairs;
    private final CorrectionReviewRepository reviewRepository;

    /** 아직 검수하지 않은 쌍의 한 페이지. 이미 검수한 사진 인식 ID를 Meal에 넘겨 뺀다. */
    @Transactional(readOnly = true)
    public CorrectionPairPage findUnreviewed(CorrectionPairFilter filter, int page, int size) {
        return mealPairs.findPairs(
                filter, reviewRepository.findAllPhotoRecognitionIds(), page, size);
    }

    /**
     * 쌍 하나와 그 검수 결과. 검수한 쌍도 볼 수 있다.
     *
     * @throws BusinessException 검수 대상이 아니면 {@code NOT_FOUND}
     */
    @Transactional(readOnly = true)
    public CorrectionPairDetail findDetail(long photoRecognitionId) {
        return mealPairs
                .findPair(photoRecognitionId)
                .map(
                        pair ->
                                new CorrectionPairDetail(
                                        pair,
                                        reviewRepository
                                                .findByPhotoRecognitionId(photoRecognitionId)
                                                .orElse(null)))
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    /**
     * 쌍의 사진. 위치 정보는 Meal이 지워서 준다.
     *
     * @throws BusinessException 검수 대상이 아니면 {@code NOT_FOUND}
     */
    @Transactional(readOnly = true)
    public CorrectionPairPhoto findPhoto(long photoRecognitionId) {
        return mealPairs
                .findPairPhoto(photoRecognitionId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }
}

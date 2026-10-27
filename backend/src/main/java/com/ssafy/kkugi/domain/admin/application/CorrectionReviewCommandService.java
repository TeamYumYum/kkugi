package com.ssafy.kkugi.domain.admin.application;

import com.ssafy.kkugi.domain.admin.model.CorrectionReview;
import com.ssafy.kkugi.domain.admin.model.CorrectionReviewRepository;
import com.ssafy.kkugi.domain.admin.model.RejectReason;
import com.ssafy.kkugi.domain.admin.model.ReviewDecision;
import com.ssafy.kkugi.domain.meal.application.MealCorrectionPairQueryService;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 관리자 단건 승인·반려(REQ-ADMIN-05·07, docs/design/models/admin.md 1.1). 쌍 하나에 검수 결과 하나만 저장하고 바꾸지 않는다
 * (Q-ADMIN-05). ADMIN 역할은 컨트롤러가 확인한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CorrectionReviewCommandService {

    private final MealCorrectionPairQueryService mealPairs;
    private final CorrectionReviewRepository reviewRepository;

    /**
     * 쌍을 검수한다. 판정과 사유의 조합, 검수 대상, 중복 순서로 확인한다.
     *
     * <p>두 관리자가 동시에 중복 확인을 지나면 DB 유일 키가 한쪽을 막는다. 막힌 쪽도 이미 검수한 경우와 같은 오류로 바꾸고, 트랜잭션은 되돌린다. 처음 저장된
     * 결과는 그대로 남는다.
     *
     * @throws BusinessException 조합이 틀리면 {@code INVALID_INPUT}, 검수 대상이 아니면 {@code NOT_FOUND}, 이미
     *     검수했으면 {@code ADMIN_ALREADY_REVIEWED}
     */
    @Transactional
    public CorrectionReview review(
            long photoRecognitionId,
            long reviewerId,
            ReviewDecision decision,
            RejectReason reason) {
        // 1보다 작은 ID는 쌍이 될 수 없다. 상세 조회처럼 404로 답하고 모델의 ID 검사 문구가 응답에 실리지 않게 한다
        if (photoRecognitionId < 1) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        CorrectionReview review =
                CorrectionReview.decide(photoRecognitionId, reviewerId, decision, reason);
        if (mealPairs.findPair(photoRecognitionId).isEmpty()) {
            throw new BusinessException(ErrorCode.NOT_FOUND);
        }
        if (reviewRepository.findByPhotoRecognitionId(photoRecognitionId).isPresent()) {
            throw new BusinessException(ErrorCode.ADMIN_ALREADY_REVIEWED);
        }
        try {
            return reviewRepository.saveAndFlush(review);
        } catch (DataIntegrityViolationException e) {
            // 유일 키 말고 다른 제약에 막혀도 여기로 온다. 잘못된 409를 추적할 수 있게 원인을 남긴다
            log.warn("검수 저장이 제약에 막혀 이미 검수한 쌍으로 응답한다. photoRecognitionId={}", photoRecognitionId, e);
            throw new BusinessException(ErrorCode.ADMIN_ALREADY_REVIEWED);
        }
    }
}

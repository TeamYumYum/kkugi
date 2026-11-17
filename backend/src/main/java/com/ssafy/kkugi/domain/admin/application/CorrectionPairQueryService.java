package com.ssafy.kkugi.domain.admin.application;

import com.ssafy.kkugi.domain.admin.model.CorrectionReview;
import com.ssafy.kkugi.domain.admin.model.CorrectionReviewRepository;
import com.ssafy.kkugi.domain.admin.model.ReviewDecision;
import com.ssafy.kkugi.domain.admin.model.ReviewedDecision;
import com.ssafy.kkugi.domain.meal.application.CorrectionPairFilter;
import com.ssafy.kkugi.domain.meal.application.CorrectionPairPage;
import com.ssafy.kkugi.domain.meal.application.CorrectionPairView;
import com.ssafy.kkugi.domain.meal.application.MealCorrectionPairQueryService;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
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
     * 조건에 맞는 검수 대상 쌍 전체의 현황(REQ-ADMIN-08). 수정 여부는 Meal이 조회할 때 계산한 값을 센다(docs/design/models/meal.md
     * 6장). 쌍 전체를 한 페이지로 받아 메모리에서 세며, 목록과 같은 데모 규모 전제다.
     */
    @Transactional(readOnly = true)
    public CorrectionPairStats findStats(CorrectionPairFilter filter) {
        List<CorrectionPairView> pairs =
                mealPairs.findPairs(filter, List.of(), 0, Integer.MAX_VALUE).items();
        Map<Long, ReviewDecision> decisions =
                reviewRepository.findAllDecisions().stream()
                        .collect(
                                Collectors.toMap(
                                        ReviewedDecision::photoRecognitionId,
                                        ReviewedDecision::decision));
        long approved = 0;
        long rejected = 0;
        long corrected = 0;
        for (CorrectionPairView pair : pairs) {
            ReviewDecision decision = decisions.get(pair.photoRecognitionId());
            if (decision == ReviewDecision.APPROVED) {
                approved++;
            } else if (decision == ReviewDecision.REJECTED) {
                rejected++;
            }
            if (pair.corrected()) {
                corrected++;
            }
        }
        return CorrectionPairStats.of(approved, rejected, pairs.size(), corrected);
    }

    /**
     * 승인한 쌍 전체(REQ-ADMIN-09). 사진 인식 ID 오름차순이라 같은 승인 쌍이면 같은 순서다. 반려한 쌍과 검수하지 않은 쌍은 넣지 않는다. 검수 대상 전체를
     * 읽어 승인한 쌍만 남기며, 목록과 같은 데모 규모 전제다.
     */
    @Transactional(readOnly = true)
    public List<ApprovedCorrectionPair> findApproved() {
        Map<Long, LocalDateTime> approvedAt =
                reviewRepository.findByDecision(ReviewDecision.APPROVED).stream()
                        .collect(
                                Collectors.toMap(
                                        CorrectionReview::getPhotoRecognitionId,
                                        CorrectionReview::getCreatedAt));
        if (approvedAt.isEmpty()) {
            return List.of();
        }
        return mealPairs
                .findPairs(CorrectionPairFilter.none(), List.of(), 0, Integer.MAX_VALUE)
                .items()
                .stream()
                .filter(pair -> approvedAt.containsKey(pair.photoRecognitionId()))
                .sorted(Comparator.comparingLong(CorrectionPairView::photoRecognitionId))
                .map(
                        pair ->
                                new ApprovedCorrectionPair(
                                        pair, approvedAt.get(pair.photoRecognitionId())))
                .toList();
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
}

package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.model.Meal;
import com.ssafy.kkugi.domain.meal.model.MealItem;
import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognition;
import com.ssafy.kkugi.domain.meal.model.PhotoMealCorrection;
import com.ssafy.kkugi.domain.meal.model.RecognitionCandidate;
import com.ssafy.kkugi.domain.meal.model.RecognitionRegion;
import com.ssafy.kkugi.domain.meal.model.RegionBox;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;

/**
 * Admin이 검수할 예측·수정 쌍 하나(docs/design/models/meal.md 6장 "Admin 공개 조회 계약"). 사진 인식과 그것을 가리키는 식사로 조립한다.
 * Meal의 model 타입을 담지 않고, 회원 ID·식사 ID처럼 회원을 알아볼 단서를 넣지 않는다(Q-ADMIN-02).
 *
 * @param recognizedAt 인식 시각(한국 시간)
 * @param candidates 모델의 원본 후보. 영역 번호, 순위 차례이며 1개 이상이다
 * @param regions 인식 영역과 그 상자. 영역 번호 차례이며 1개 이상이다(S15P31E101-744)
 * @param items 식사의 지금 항목. 저장한 차례다
 * @param corrected 회원이 인식 결과의 음식을 고쳤는지(모델 3장 도메인 서비스로 계산)
 * @param eatenAt 식사한 시각(한국 시간)
 * @param mealType 식사 구분의 이름. {@code BREAKFAST}, {@code LUNCH}, {@code DINNER}, {@code SNACK}
 * @param deleted 회원이 식사를 지웠는지
 * @param photoUrl 사진을 읽을 주소. 페이지로 자른 뒤에 채운다. S3로 옮기기 전에 저장된 사진이면 없다(S15P31E101-387)
 */
public record CorrectionPairView(
        long photoRecognitionId,
        LocalDateTime recognizedAt,
        String modelName,
        String modelVersion,
        List<Candidate> candidates,
        List<Region> regions,
        List<Item> items,
        boolean corrected,
        LocalDateTime eatenAt,
        String mealType,
        boolean deleted,
        String photoUrl) {

    /**
     * @param regionNo 후보가 속한 인식 영역의 번호(S15P31E101-660)
     * @param rank 영역 안의 순위
     * @param foodId 음식 목록에 있는 음식이면 그 ID, 없으면 null
     * @param grams 추정한 양. 목록에 없는 음식은 0
     * @param modelFoodCode 모델이 예측한 클래스 코드. 재학습 라벨을 모델 클래스에 잇는 데 쓴다(S15P31E101-744)
     */
    public record Candidate(
            int regionNo,
            int rank,
            String foodName,
            Long foodId,
            int grams,
            BigDecimal confidence,
            String modelFoodCode) {

        static Candidate from(RecognitionCandidate candidate) {
            return new Candidate(
                    candidate.getRegionNo(),
                    candidate.getRank(),
                    candidate.getFoodName(),
                    candidate.getFoodId(),
                    candidate.getAmount().grams(),
                    candidate.getConfidence(),
                    candidate.getModelFoodCode());
        }
    }

    /**
     * 인식 영역 하나의 위치.
     *
     * @param regionNo 영역 번호(1부터)
     * @param box 영역의 상자. 사진 전체를 한 영역으로 인식했으면 null
     */
    public record Region(int regionNo, Box box) {

        static Region from(RecognitionRegion region) {
            RegionBox box = region.box();
            return new Region(
                    region.regionNo(),
                    box == null
                            ? null
                            : new Box(box.getX(), box.getY(), box.getWidth(), box.getHeight()));
        }
    }

    /** 정방향 사진의 너비와 높이를 1로 본 0~1 좌표의 상자. 왼쪽 위가 원점이다. */
    public record Box(BigDecimal x, BigDecimal y, BigDecimal width, BigDecimal height) {}

    /**
     * @param foodId 음식 목록에 있는 음식이면 그 ID, 없으면 null
     * @param personalFood 회원이 만든 개인 음식인지. 학습 데이터셋은 개인 음식을 라벨로 쓰지 않는다(S15P31E101-744)
     * @param candidateRegionNo 이 항목이 온 후보의 영역 번호. 후보에 없던 음식이면 null
     * @param candidateRank 이 항목이 온 후보의 영역 안 순위. 후보에 없던 음식이면 null
     */
    public record Item(
            String foodName,
            Long foodId,
            boolean personalFood,
            int grams,
            Integer candidateRegionNo,
            Integer candidateRank) {

        static Item from(MealItem item, Set<Long> personalFoodIds) {
            return new Item(
                    item.getFoodName(),
                    item.getFoodId(),
                    item.getFoodId() != null && personalFoodIds.contains(item.getFoodId()),
                    item.getAmount().grams(),
                    item.getCandidateRegionNo(),
                    item.getCandidateRank());
        }
    }

    /**
     * @param personalFoodIds 회원 개인 음식의 ID. 식사 항목의 음식 가운데 개인 음식을 표시한다
     */
    static CorrectionPairView of(
            MealPhotoRecognition recognition, Meal meal, Set<Long> personalFoodIds) {
        List<RecognitionCandidate> candidates = recognition.getCandidates();
        List<MealItem> items = meal.getItems();
        List<RecognitionRegion> regions = recognition.getRegions();
        return new CorrectionPairView(
                recognition.getId(),
                recognition.getCreatedAt(),
                recognition.getModel().name(),
                recognition.getModel().version(),
                candidates.stream().map(Candidate::from).toList(),
                regions.stream().map(Region::from).toList(),
                items.stream().map(item -> Item.from(item, personalFoodIds)).toList(),
                PhotoMealCorrection.isCorrected(regions, items),
                meal.getEatenAt(),
                meal.getMealType().name(),
                meal.isDeleted(),
                null);
    }

    CorrectionPairView withPhotoUrl(String url) {
        return new CorrectionPairView(
                photoRecognitionId,
                recognizedAt,
                modelName,
                modelVersion,
                candidates,
                regions,
                items,
                corrected,
                eatenAt,
                mealType,
                deleted,
                url);
    }
}

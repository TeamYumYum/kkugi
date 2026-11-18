package com.ssafy.kkugi.domain.admin.model;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/**
 * 검수 결과 저장소. 검수 결과는 지우지 않으므로(Q-ADMIN-05) {@code JpaRepository}를 상속하지 않고 저장과 조회만 연다.
 * {@code @Immutable}은 갱신만 막고 삭제는 막지 않기 때문이다.
 */
public interface CorrectionReviewRepository extends Repository<CorrectionReview, Long> {

    CorrectionReview saveAndFlush(CorrectionReview review);

    /** 쌍 하나의 검수 결과. 유일 키가 photo_recognition_id라 인덱스를 탄다. */
    Optional<CorrectionReview> findByPhotoRecognitionId(Long photoRecognitionId);

    /** 검수한 쌍의 사진 인식 ID 전체. 검수 목록에서 이미 검수한 쌍을 빼는 데 쓴다(docs/design/models/admin.md 3장). */
    @Query("select r.photoRecognitionId from CorrectionReview r")
    List<Long> findAllPhotoRecognitionIds();

    /** 검수한 쌍의 사진 인식 ID와 판정 전체. 검수 현황에서 판정별 건수를 세는 데 쓴다(REQ-ADMIN-08). */
    @Query(
            "select new com.ssafy.kkugi.domain.admin.model.ReviewedDecision(r.photoRecognitionId,"
                    + " r.decision) from CorrectionReview r")
    List<ReviewedDecision> findAllDecisions();

    /** 그 판정의 검수 결과 전체. 승인한 쌍으로 학습 데이터셋을 만드는 데 쓴다(REQ-ADMIN-09). */
    List<CorrectionReview> findByDecision(ReviewDecision decision);
}

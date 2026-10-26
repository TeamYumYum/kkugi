package com.ssafy.kkugi.domain.admin.model;

import java.util.Optional;
import org.springframework.data.repository.Repository;

/**
 * 검수 결과 저장소. 검수 결과는 지우지 않으므로(Q-ADMIN-05) {@code JpaRepository}를 상속하지 않고 저장과 조회만 연다.
 * {@code @Immutable}은 갱신만 막고 삭제는 막지 않기 때문이다.
 */
public interface CorrectionReviewRepository extends Repository<CorrectionReview, Long> {

    CorrectionReview saveAndFlush(CorrectionReview review);

    /** 쌍 하나의 검수 결과. 유일 키가 photo_recognition_id라 인덱스를 탄다. */
    Optional<CorrectionReview> findByPhotoRecognitionId(Long photoRecognitionId);
}

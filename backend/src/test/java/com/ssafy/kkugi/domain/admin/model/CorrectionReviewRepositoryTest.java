package com.ssafy.kkugi.domain.admin.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;

// 플랜 S15P31E101-203 T5~T7. 검수 결과의 저장, 쌍 하나에 결과 하나 제약, 저장 뒤 불변.
@SpringBootTest
@Transactional
class CorrectionReviewRepositoryTest {

    private static final long PHOTO_RECOGNITION_ID = 7L;
    private static final long REVIEWER_ID = 3L;

    @Autowired private CorrectionReviewRepository repository;
    @Autowired private EntityManager entityManager;

    @Test
    void 저장한_검수_결과를_다시_읽으면_모든_칸과_검수_시각이_남는다() {
        repository.saveAndFlush(
                CorrectionReview.reject(PHOTO_RECOGNITION_ID, REVIEWER_ID, RejectReason.NOT_FOOD));
        entityManager.clear();

        CorrectionReview found =
                repository.findByPhotoRecognitionId(PHOTO_RECOGNITION_ID).orElseThrow();

        assertThat(found.getPhotoRecognitionId()).isEqualTo(PHOTO_RECOGNITION_ID);
        assertThat(found.getReviewerId()).isEqualTo(REVIEWER_ID);
        assertThat(found.getDecision()).isEqualTo(ReviewDecision.REJECTED);
        assertThat(found.getRejectReason()).isEqualTo(RejectReason.NOT_FOOD);
        assertThat(found.getCreatedAt()).isNotNull();
        assertThat(repository.findByPhotoRecognitionId(PHOTO_RECOGNITION_ID + 1)).isEmpty();
    }

    @Test
    void 같은_사진_인식에_두_번째_검수를_저장하지_못한다() {
        repository.saveAndFlush(CorrectionReview.approve(PHOTO_RECOGNITION_ID, REVIEWER_ID));

        assertThatThrownBy(
                        () ->
                                repository.saveAndFlush(
                                        CorrectionReview.reject(
                                                PHOTO_RECOGNITION_ID,
                                                REVIEWER_ID + 1,
                                                RejectReason.OTHER)))
                .isInstanceOf(DataIntegrityViolationException.class);
        entityManager.clear();

        CorrectionReview found =
                repository.findByPhotoRecognitionId(PHOTO_RECOGNITION_ID).orElseThrow();
        assertThat(found.getDecision()).isEqualTo(ReviewDecision.APPROVED);
        assertThat(found.getReviewerId()).isEqualTo(REVIEWER_ID);
        assertThat(found.getRejectReason()).isNull();
    }

    @Test
    void 저장한_검수_결과를_바꿔도_DB에_반영되지_않는다() {
        CorrectionReview saved =
                repository.saveAndFlush(
                        CorrectionReview.approve(PHOTO_RECOGNITION_ID, REVIEWER_ID));

        // 값을 바꾸는 메서드가 없으므로, 누군가 필드를 직접 바꿔도 @Immutable이 갱신을 막는지 본다
        ReflectionTestUtils.setField(saved, "decision", ReviewDecision.REJECTED);
        ReflectionTestUtils.setField(saved, "rejectReason", RejectReason.OTHER);
        repository.saveAndFlush(saved);
        entityManager.clear();

        CorrectionReview found =
                repository.findByPhotoRecognitionId(PHOTO_RECOGNITION_ID).orElseThrow();
        assertThat(found.getDecision()).isEqualTo(ReviewDecision.APPROVED);
        assertThat(found.getRejectReason()).isNull();
    }
}

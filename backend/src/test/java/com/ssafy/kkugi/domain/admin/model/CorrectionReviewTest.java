package com.ssafy.kkugi.domain.admin.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

// 플랜 S15P31E101-203 T1~T4. 검수 결과의 승인·반려 규칙과 필수값(docs/design/models/admin.md 1.1).
class CorrectionReviewTest {

    @Test
    void 승인하면_사진_인식과_검수자와_승인이_남고_반려_사유가_없다() {
        CorrectionReview review = CorrectionReview.approve(7, 3);

        assertThat(review.getPhotoRecognitionId()).isEqualTo(7L);
        assertThat(review.getReviewerId()).isEqualTo(3L);
        assertThat(review.getDecision()).isEqualTo(ReviewDecision.APPROVED);
        assertThat(review.getRejectReason()).isNull();
    }

    @Test
    void 반려하면_고른_사유가_남는다() {
        CorrectionReview review = CorrectionReview.reject(7, 3, RejectReason.PHOTO_UNUSABLE);

        assertThat(review.getPhotoRecognitionId()).isEqualTo(7L);
        assertThat(review.getReviewerId()).isEqualTo(3L);
        assertThat(review.getDecision()).isEqualTo(ReviewDecision.REJECTED);
        assertThat(review.getRejectReason()).isEqualTo(RejectReason.PHOTO_UNUSABLE);
    }

    @Test
    void 반려_사유가_없으면_반려하지_못한다() {
        assertInvalidInput(() -> CorrectionReview.reject(7, 3, null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"approvePhotoZero", "approveReviewerZero", "rejectPhotoNegative"})
    void 사진_인식_ID나_검수자_ID가_1보다_작으면_만들지_못한다(String input) {
        ThrowingCallable create =
                switch (input) {
                    case "approvePhotoZero" -> () -> CorrectionReview.approve(0, 3);
                    case "approveReviewerZero" -> () -> CorrectionReview.approve(7, 0);
                    case "rejectPhotoNegative" ->
                            () -> CorrectionReview.reject(-1, 3, RejectReason.OTHER);
                    default -> throw new IllegalArgumentException(input);
                };

        assertInvalidInput(create);
    }

    // 플랜 S15P31E101-204 T1. 관리자가 고른 판정과 사유의 조합(REQ-ADMIN-05)
    @Test
    void 판정으로_검수하면_승인에는_사유가_없고_반려에는_사유가_있어야_한다() {
        CorrectionReview approved = CorrectionReview.decide(7, 3, ReviewDecision.APPROVED, null);
        CorrectionReview rejected =
                CorrectionReview.decide(7, 3, ReviewDecision.REJECTED, RejectReason.NOT_FOOD);

        assertThat(approved.getDecision()).isEqualTo(ReviewDecision.APPROVED);
        assertThat(approved.getRejectReason()).isNull();
        assertThat(approved.getReviewerId()).isEqualTo(3L);
        assertThat(rejected.getDecision()).isEqualTo(ReviewDecision.REJECTED);
        assertThat(rejected.getRejectReason()).isEqualTo(RejectReason.NOT_FOOD);
        assertInvalidInput(
                () -> CorrectionReview.decide(7, 3, ReviewDecision.APPROVED, RejectReason.OTHER));
        assertInvalidInput(() -> CorrectionReview.decide(7, 3, ReviewDecision.REJECTED, null));
        assertInvalidInput(() -> CorrectionReview.decide(7, 3, null, null));
    }

    private static void assertInvalidInput(ThrowingCallable create) {
        assertThatThrownBy(create)
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode")
                .isEqualTo(ErrorCode.INVALID_INPUT);
    }
}

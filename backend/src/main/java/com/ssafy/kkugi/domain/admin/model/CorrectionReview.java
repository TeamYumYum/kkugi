package com.ssafy.kkugi.domain.admin.model;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Immutable;

/**
 * 검수 결과(docs/design/models/admin.md 2장, ERD 7장 {@code correction_review}). 관리자가 예측·수정 쌍 하나를 승인하거나
 * 반려한 기록이다.
 *
 * <p>쌍은 Meal의 사진 인식 ID로 가리킨다. 쌍 하나에 결과 하나이며 DB 유일 키가 지킨다. 만든 뒤 바꾸거나 지우지 않는다(Q-ADMIN-05). 그래서 값을 바꾸는
 * 메서드가 없고, 저장 뒤 변경은 DB에 반영되지 않는다.
 */
@Entity
@Immutable
@Table(
        name = "correction_review",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_correction_review_photo_recognition_id",
                        columnNames = "photo_recognition_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class CorrectionReview {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Meal 사진 인식 ID 참조. 다른 컨텍스트라 객체로 들지 않는다. */
    @Column(name = "photo_recognition_id", nullable = false)
    private Long photoRecognitionId;

    /** 검수한 관리자의 Member ID 참조. */
    @Column(name = "reviewer_id", nullable = false)
    private Long reviewerId;

    @Enumerated(EnumType.STRING)
    @Column(name = "decision", nullable = false, length = 30)
    private ReviewDecision decision;

    /** 반려 사유. 승인이면 없다. */
    @Enumerated(EnumType.STRING)
    @Column(name = "reject_reason", length = 30)
    private RejectReason rejectReason;

    /** 검수 시각. */
    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    /** 쌍을 승인한다. 승인에는 사유가 없다. */
    public static CorrectionReview approve(long photoRecognitionId, long reviewerId) {
        return new CorrectionReview(photoRecognitionId, reviewerId, ReviewDecision.APPROVED, null);
    }

    /** 쌍을 반려한다. 반려 사유를 골라야 한다(REQ-ADMIN-05). */
    public static CorrectionReview reject(
            long photoRecognitionId, long reviewerId, RejectReason reason) {
        if (reason == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "반려하려면 반려 사유를 골라야 한다");
        }
        return new CorrectionReview(
                photoRecognitionId, reviewerId, ReviewDecision.REJECTED, reason);
    }

    /**
     * 관리자가 고른 판정으로 쌍을 검수한다(REQ-ADMIN-05). 승인에는 사유가 없고 반려에는 사유가 있어야 한다.
     *
     * @throws BusinessException 판정이 없거나, 승인에 사유가 있거나, 반려에 사유가 없으면 {@code INVALID_INPUT}
     */
    public static CorrectionReview decide(
            long photoRecognitionId,
            long reviewerId,
            ReviewDecision decision,
            RejectReason reason) {
        if (decision == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "검수 판정을 골라야 한다");
        }
        return switch (decision) {
            case APPROVED -> {
                if (reason != null) {
                    throw new BusinessException(ErrorCode.INVALID_INPUT, "승인에는 반려 사유를 붙이지 않는다");
                }
                yield approve(photoRecognitionId, reviewerId);
            }
            case REJECTED -> reject(photoRecognitionId, reviewerId, reason);
        };
    }

    private CorrectionReview(
            long photoRecognitionId,
            long reviewerId,
            ReviewDecision decision,
            RejectReason rejectReason) {
        if (photoRecognitionId < 1 || reviewerId < 1) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "사진 인식 ID와 검수자 ID는 1 이상이다");
        }
        this.photoRecognitionId = photoRecognitionId;
        this.reviewerId = reviewerId;
        this.decision = decision;
        this.rejectReason = rejectReason;
    }
}

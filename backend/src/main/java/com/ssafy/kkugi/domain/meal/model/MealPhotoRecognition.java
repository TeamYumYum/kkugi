package com.ssafy.kkugi.domain.meal.model;

import jakarta.persistence.CascadeType;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToOne;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 사진 인식 애그리거트의 루트(docs/design/models/meal.md 2.2). 회원이 보낸 사진과 그 사진을 인식한 결과를 담는다.
 *
 * <p>식사보다 먼저 생기고, 만들 때 성공이나 실패가 정해져 바뀌지 않으며, 지우지 않는다(REQ-MEAL-04·12, REQ-NF-09). 인식에 실패해도 사진은
 * 남는다(Q-MEAL-18). 식사 기록은 이 ID로 사진 인식을 가리킨다(S15P31E101-175). 생성 시각이 인식 시각이다.
 */
@Entity
@Table(name = "meal_photo_recognition")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MealPhotoRecognition {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 사진을 보낸 회원. 회원이 탈퇴하면 지워져 없다. 사진과 결과는 비식별화한 채 남는다(REQ-NF-09, Q-NF-04). */
    @Column(name = "member_id")
    private Long memberId;

    @OneToOne(fetch = FetchType.LAZY, optional = false, cascade = CascadeType.PERSIST)
    @JoinColumn(name = "photo_id", nullable = false, unique = true)
    private MealPhoto photo;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "status", nullable = false, length = 30)
    private RecognitionStatus status;

    /** 실패한 이유. 성공이면 없다. */
    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "failure_reason", length = 30)
    private RecognitionFailure failureReason;

    /** 인식에 쓴 모델. 성공이면 있고 실패면 없다. */
    @Embedded private RecognitionModel model;

    /** 후보. 성공이면 순위 1부터 빠짐없이 1~3개이고, 실패면 없다. */
    @ElementCollection
    @CollectionTable(
            name = "meal_photo_recognition_candidate",
            joinColumns = @JoinColumn(name = "recognition_id"))
    @OrderBy("rank ASC")
    private List<RecognitionCandidate> candidates = new ArrayList<>();

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    private MealPhotoRecognition(long memberId, MealPhoto photo, RecognitionStatus status) {
        this.memberId = memberId;
        this.photo = Objects.requireNonNull(photo, "photo");
        this.status = status;
    }

    /**
     * 인식에 성공한 결과. 후보는 사진에서 찾은 서로 다른 음식 1개 이상 3개 이하이며, 순위는 1부터 빠짐없이 이어진다(REQ-MEAL-02, Q-MEAL-01).
     *
     * @throws IllegalArgumentException 후보가 이 규칙을 어기면. 인식 서버의 응답이 계약을 어긴 경우다
     */
    public static MealPhotoRecognition recognized(
            long memberId,
            MealPhoto photo,
            RecognitionModel model,
            List<RecognitionCandidate> candidates) {
        requireCandidates(candidates);
        MealPhotoRecognition recognition =
                new MealPhotoRecognition(memberId, photo, RecognitionStatus.RECOGNIZED);
        recognition.model = Objects.requireNonNull(model, "model");
        recognition.candidates.addAll(candidates);
        return recognition;
    }

    /** 인식하지 못한 결과. 후보와 모델 없이 사진과 실패 이유만 남는다. */
    public static MealPhotoRecognition failed(
            long memberId, MealPhoto photo, RecognitionFailure reason) {
        MealPhotoRecognition recognition =
                new MealPhotoRecognition(memberId, photo, RecognitionStatus.FAILED);
        recognition.failureReason = Objects.requireNonNull(reason, "reason");
        return recognition;
    }

    public boolean isRecognized() {
        return status == RecognitionStatus.RECOGNIZED;
    }

    public List<RecognitionCandidate> getCandidates() {
        return List.copyOf(candidates);
    }

    private static void requireCandidates(List<RecognitionCandidate> candidates) {
        if (candidates == null
                || candidates.isEmpty()
                || candidates.size() > RecognitionCandidate.MAX_RANK) {
            throw new IllegalArgumentException(
                    "인식 후보는 1개 이상 " + RecognitionCandidate.MAX_RANK + "개 이하여야 한다");
        }
        Set<String> names = new HashSet<>();
        for (int i = 0; i < candidates.size(); i++) {
            RecognitionCandidate candidate = candidates.get(i);
            if (candidate.getRank() != i + 1) {
                throw new IllegalArgumentException("인식 후보의 순위는 1부터 빠짐없이 차례로 이어져야 한다");
            }
            if (i > 0
                    && candidates.get(i - 1).getConfidence().compareTo(candidate.getConfidence())
                            < 0) {
                throw new IllegalArgumentException("인식 후보는 신뢰도가 높은 순서여야 한다");
            }
            if (!names.add(candidate.getFoodName())) {
                throw new IllegalArgumentException("인식 후보는 서로 다른 음식이어야 한다");
            }
        }
    }
}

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
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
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
@Table(
        name = "meal_photo_recognition",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_meal_photo_recognition_client_uuid",
                        columnNames = "client_uuid"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MealPhotoRecognition {

    /** 한 사진의 영역 수 상한. 영역마다 후보 3개이므로 식사의 후보 수 합은 18 이하다(S15P31E101-661). */
    public static final int MAX_REGIONS = 6;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 사진을 보낸 회원. 회원이 탈퇴하면 지워져 없다. 사진과 결과는 비식별화한 채 남는다(REQ-NF-09, Q-NF-04). */
    @Column(name = "member_id")
    private Long memberId;

    /** 폰이 사진마다 만든 요청 식별 값. 같은 사진을 다시 보낸 요청을 가린다(S15P31E101-719). 값 없이 보낸 요청과 그 전의 사진 인식은 없다. */
    @Column(name = "client_uuid", length = 36)
    private String clientUuid;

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

    /** 후보. 성공이면 영역마다 순위 1부터 빠짐없이 1~3개이고, 실패면 없다. 영역은 이 행들의 영역 번호로 묶는다. */
    @ElementCollection
    @CollectionTable(
            name = "meal_photo_recognition_candidate",
            joinColumns = @JoinColumn(name = "recognition_id"))
    @OrderBy("regionNo ASC, rank ASC")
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
     * 인식에 성공한 결과. 영역은 1~{@value #MAX_REGIONS}개이고 번호 1부터 빠짐없이 이어진다. 영역이 둘 이상이면 모두 상자가 있고, 하나면 상자가 없을
     * 수 있다. 영역마다 후보는 한 음식의 대안 1개 이상 3개 이하이고, 순위는 1부터 이어지며, 신뢰도가 높은 순서이고, 이름이 겹치지 않는다(REQ-MEAL-02,
     * Q-MEAL-01, S15P31E101-660).
     *
     * @throws IllegalArgumentException 영역이나 후보가 이 규칙을 어기면. 인식 서버의 응답이 계약을 어긴 경우다
     */
    public static MealPhotoRecognition recognized(
            long memberId,
            MealPhoto photo,
            RecognitionModel model,
            List<RecognitionRegion> regions) {
        requireRegions(regions);
        MealPhotoRecognition recognition =
                new MealPhotoRecognition(memberId, photo, RecognitionStatus.RECOGNIZED);
        recognition.model = Objects.requireNonNull(model, "model");
        for (RecognitionRegion region : regions) {
            for (RecognitionCandidate candidate : region.candidates()) {
                recognition.candidates.add(candidate.placedIn(region.regionNo(), region.box()));
            }
        }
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

    /**
     * 저장하기 전에 요청 식별 값을 붙인다. 저장한 뒤에는 바뀌지 않는다.
     *
     * @throws IllegalStateException 이미 저장했거나 값이 붙어 있으면
     */
    public MealPhotoRecognition requestedAs(UUID clientUuid) {
        if (id != null || this.clientUuid != null) {
            throw new IllegalStateException("요청 식별 값은 저장 전에 한 번만 붙인다");
        }
        this.clientUuid = Objects.requireNonNull(clientUuid, "clientUuid").toString();
        return this;
    }

    /** 이 회원이 보낸 사진 인식인지. 회원이 탈퇴해 회원 ID가 지워졌으면 누구의 것도 아니다. */
    public boolean isOwnedBy(long memberId) {
        return this.memberId != null && this.memberId == memberId;
    }

    public boolean isRecognized() {
        return status == RecognitionStatus.RECOGNIZED;
    }

    /** 모든 영역의 후보. 영역 번호, 순위 차례다. 실패면 비어 있다. */
    public List<RecognitionCandidate> getCandidates() {
        return List.copyOf(candidates);
    }

    /** 후보를 영역으로 묶은 값. 영역 번호 차례이고 실패면 비어 있다. */
    public List<RecognitionRegion> getRegions() {
        Map<Integer, List<RecognitionCandidate>> byRegion = new TreeMap<>();
        for (RecognitionCandidate candidate : candidates) {
            byRegion.computeIfAbsent(candidate.getRegionNo(), no -> new ArrayList<>())
                    .add(candidate);
        }
        List<RecognitionRegion> regions = new ArrayList<>();
        byRegion.forEach(
                (no, list) -> {
                    list.sort(Comparator.comparingInt(RecognitionCandidate::getRank));
                    regions.add(RecognitionRegion.ofRows(no, list));
                });
        return List.copyOf(regions);
    }

    private static void requireRegions(List<RecognitionRegion> regions) {
        if (regions == null || regions.isEmpty()) {
            throw new IllegalArgumentException("인식 영역은 1개 이상이어야 한다");
        }
        if (regions.size() > MAX_REGIONS) {
            throw new IllegalArgumentException("인식 영역은 " + MAX_REGIONS + "개 이하여야 한다");
        }
        for (int i = 0; i < regions.size(); i++) {
            RecognitionRegion region = Objects.requireNonNull(regions.get(i), "region");
            if (region.regionNo() != i + 1) {
                throw new IllegalArgumentException("인식 영역 번호는 1부터 빠짐없이 차례로 이어져야 한다");
            }
            if (region.box() == null && regions.size() > 1) {
                throw new IllegalArgumentException("영역이 둘 이상이면 모든 영역에 상자가 있어야 한다");
            }
            requireCandidates(region.candidates());
        }
    }

    private static void requireCandidates(List<RecognitionCandidate> candidates) {
        if (candidates.isEmpty() || candidates.size() > RecognitionCandidate.MAX_RANK) {
            throw new IllegalArgumentException(
                    "영역의 인식 후보는 1개 이상 " + RecognitionCandidate.MAX_RANK + "개 이하여야 한다");
        }
        Set<String> names = new HashSet<>();
        for (int i = 0; i < candidates.size(); i++) {
            RecognitionCandidate candidate = candidates.get(i);
            if (candidate.getRank() != i + 1) {
                throw new IllegalArgumentException("인식 후보의 순위는 영역마다 1부터 빠짐없이 차례로 이어져야 한다");
            }
            if (i > 0
                    && candidates.get(i - 1).getConfidence().compareTo(candidate.getConfidence())
                            < 0) {
                throw new IllegalArgumentException("인식 후보는 신뢰도가 높은 순서여야 한다");
            }
            if (!names.add(candidate.getFoodName())) {
                throw new IllegalArgumentException("한 영역의 인식 후보는 서로 다른 음식이어야 한다");
            }
        }
    }
}

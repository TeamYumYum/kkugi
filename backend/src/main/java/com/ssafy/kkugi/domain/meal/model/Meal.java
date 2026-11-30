package com.ssafy.kkugi.domain.meal.model;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import jakarta.persistence.CollectionTable;
import jakarta.persistence.Column;
import jakarta.persistence.ElementCollection;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OrderColumn;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 식사 기록 애그리거트의 루트. 회원이 먹은 음식 항목, 식사 구분, 식사한 시각을 담는다.
 *
 * <p>시각은 모두 한국 시간이다(REQ-NF-06). 명령은 현재 시각을 인자로 받아 당일 규칙을 판단한다. 서버가 명령을 받은 시각이 기준이다.
 */
@Entity
@Table(
        name = "meal",
        uniqueConstraints = {
            @UniqueConstraint(name = "uk_meal_client_uuid", columnNames = "client_uuid"),
            @UniqueConstraint(
                    name = "uk_meal_photo_recognition_id",
                    columnNames = "photo_recognition_id")
        })
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Meal {

    private static final Pattern UUID_FORMAT =
            Pattern.compile(
                    "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 폰이 식사를 만드는 흐름을 열 때 만든 UUID. 재시도 중복 판별 키(멱등 키)다. 대소문자 비교는 DB 정렬 규칙을 따른다. */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "client_uuid", nullable = false, length = 36)
    private String clientUuid;

    /** 같은 UUID로 온 저장 가운데 마지막으로 적용한 저장 순번. 1 이상이며 줄지 않는다(docs/design/models/meal.md 1.1). */
    @Column(name = "client_revision", nullable = false)
    private int clientRevision;

    /**
     * 기록한 회원. 회원이 탈퇴하면 사진 식사에서는 지워져 없다(REQ-NF-09, Q-NF-04). 사진 없는 식사는 탈퇴 때 지우므로 늘 있다(DB 제약 {@code
     * ck_meal_member_id_or_photo}).
     */
    @Column(name = "member_id")
    private Long memberId;

    /** 마지막 끼니 카드에서 시작한 기록인지. 첫 저장 뒤에는 바꾸지 않는다. */
    @Column(name = "from_last_meal_card", nullable = false)
    private boolean fromLastMealCard;

    @Column(name = "eaten_at", nullable = false)
    private LocalDateTime eatenAt;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "meal_type", nullable = false, length = 30)
    private MealType mealType;

    /** 사진으로 기록한 식사가 가리키는 사진 인식. 만들 때 정하고 바꾸지 않는다. 사진 인식 하나는 식사 하나만 가리킨다(모델 1.1). */
    @Column(name = "photo_recognition_id")
    private Long photoRecognitionId;

    /**
     * 가리키는 사진 인식의 모든 영역 후보 수 합. 항목 확인에는 쓰지 않는다. 열을 지우는 일은 S15P31E101-661에서 정하므로 그때까지 값을 채운다(플랜 Q2).
     * 옛 후보를 영역으로 옮긴 뒤에는 옛 코드로 되돌릴 수 없어 롤백용이 아니다. 사진이 없거나 인식에 실패한 식사는 0이다.
     */
    @Column(name = "photo_candidate_count", nullable = false)
    private int photoCandidateCount;

    @ElementCollection
    @CollectionTable(name = "meal_item", joinColumns = @JoinColumn(name = "meal_id"))
    @OrderColumn(name = "item_order")
    private List<MealItem> items = new ArrayList<>();

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    /** 낙관적 잠금. 같은 식사를 읽은 뒤 다른 요청이 먼저 저장했으면 늦게 저장한 쪽이 실패한다. */
    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    private Meal(String clientUuid, long memberId, int clientRevision, LocalDateTime now) {
        this.clientUuid = validateClientUuid(clientUuid);
        this.memberId = memberId;
        this.clientRevision = validateClientRevision(clientRevision);
        this.createdAt = now;
    }

    /**
     * 오늘 먹은 식사를 기록한다. 식사한 시각은 오늘 0시부터 지금까지여야 한다(REQ-MEAL-07). 뒤 요청이 앞 요청을 앞질러 도착할 수 있어 첫 저장의 순번이
     * 1보다 클 수 있다.
     */
    public static Meal record(
            String clientUuid,
            long memberId,
            int clientRevision,
            LocalDateTime eatenAt,
            MealType mealType,
            List<MealItem> items,
            LocalDateTime now) {
        return record(clientUuid, memberId, clientRevision, eatenAt, mealType, items, null, now);
    }

    /**
     * 사진으로 기록한 식사. 사진 인식은 그 회원의 것이어야 하고, 항목의 (영역, 후보 순번)은 그 사진 인식에 있는 후보여야 한다(모델 1.1). {@code
     * photo}가 없으면 사진 없는 식사다. 사진 인식이 다른 식사에 이미 쓰였는지는 조율하는 쪽과 DB 유일 제약이 막는다.
     */
    public static Meal record(
            String clientUuid,
            long memberId,
            int clientRevision,
            LocalDateTime eatenAt,
            MealType mealType,
            List<MealItem> items,
            MealPhotoReference photo,
            LocalDateTime now) {
        return record(
                clientUuid, memberId, clientRevision, eatenAt, mealType, items, photo, now, false);
    }

    /** 카드 기록 여부는 생성 때만 정한다. 수정과 재전송은 처음 값을 유지한다. */
    public static Meal record(
            String clientUuid,
            long memberId,
            int clientRevision,
            LocalDateTime eatenAt,
            MealType mealType,
            List<MealItem> items,
            MealPhotoReference photo,
            LocalDateTime now,
            boolean fromLastMealCard) {
        Meal meal =
                new Meal(clientUuid, memberId, clientRevision, Objects.requireNonNull(now, "now"));
        meal.fromLastMealCard = fromLastMealCard;
        if (photo != null) {
            if (photo.memberId() != memberId) {
                throw new BusinessException(ErrorCode.INVALID_INPUT, "자기 사진 인식만 식사에 쓸 수 있다");
            }
            meal.photoRecognitionId = photo.recognitionId();
            meal.photoCandidateCount = photo.candidateCount();
        }
        meal.apply(eatenAt, mealType, items, photo, now);
        return meal;
    }

    /**
     * 같은 UUID로 다시 온 저장을 저장 순번으로 처리한다(docs/design/models/meal.md 1.1). 다른 회원의 식사면 거절한다. 낮은 순번은 적용하지
     * 않고, 같은 순번은 내용이 같을 때만 그대로 두며, 높은 순번은 {@link #change}로 고친 뒤 순번을 올린다. 적용하지 않는 요청에는 시각 규칙을 보지
     * 않는다.
     */
    public void resubmit(
            long memberId,
            int clientRevision,
            LocalDateTime eatenAt,
            MealType mealType,
            List<MealItem> items,
            LocalDateTime now) {
        resubmit(memberId, clientRevision, eatenAt, mealType, items, null, now);
    }

    /**
     * 사진 인식과 함께 다시 온 저장. UUID가 회원에 묶이듯 사진 인식에도 묶이므로, 만들 때와 다른 사진 인식(또는 사진 유무가 다름)이면 순번과 관계없이 거절한다.
     * 나머지는 {@link #resubmit(long, int, LocalDateTime, MealType, List, LocalDateTime)}과 같다.
     *
     * @param photo 요청이 가리킨 사진 인식. 사진 없는 저장이면 없다
     */
    public void resubmit(
            long memberId,
            int clientRevision,
            LocalDateTime eatenAt,
            MealType mealType,
            List<MealItem> items,
            MealPhotoReference photo,
            LocalDateTime now) {
        if (!isOwnedBy(memberId)) {
            throw new MealException.ClientUuidConflict();
        }
        if (!Objects.equals(
                this.photoRecognitionId, photo == null ? null : photo.recognitionId())) {
            throw new MealException.PhotoRecognitionConflict();
        }
        requireNotDeleted();
        validateClientRevision(clientRevision);
        if (clientRevision < this.clientRevision) {
            return;
        }
        if (clientRevision == this.clientRevision) {
            if (!hasSameContent(eatenAt, mealType, items)) {
                throw new MealException.ClientRevisionConflict();
            }
            return;
        }
        change(eatenAt, mealType, items, photo, now);
        this.clientRevision = clientRevision;
    }

    /**
     * 사진 없는 식사를 고친다. 사진 식사는 {@link #change(LocalDateTime, MealType, List, MealPhotoReference,
     * LocalDateTime)}로 고친다.
     */
    public void change(
            LocalDateTime eatenAt, MealType mealType, List<MealItem> items, LocalDateTime now) {
        change(eatenAt, mealType, items, null, now);
    }

    /**
     * 오늘 식사의 음식, 양, 식사 구분, 시각을 고친다. 지난 날짜의 식사와 지운 식사는 고칠 수 없다(REQ-MEAL-09).
     *
     * @param photo 이 식사가 가리키는 사진 인식. 항목의 후보를 확인한다. 사진 없는 식사면 없다
     */
    public void change(
            LocalDateTime eatenAt,
            MealType mealType,
            List<MealItem> items,
            MealPhotoReference photo,
            LocalDateTime now) {
        requireChangeAllowed(now);
        apply(eatenAt, mealType, items, photo, now);
    }

    /** 외부 음식 정보를 조회하기 전에 수정 가능한 식사인지 확인한다. */
    public void requireChangeAllowed(LocalDateTime now) {
        requireNotDeleted();
        requireToday(now);
    }

    /** 오늘 식사를 지운다. 이미 지운 식사를 다시 지우면 그대로 둔다(REQ-MEAL-09). */
    public void delete(LocalDateTime now) {
        if (isDeleted()) {
            return;
        }
        requireToday(now);
        this.deletedAt = now;
        this.updatedAt = now;
    }

    /** 그 회원의 식사인지. 탈퇴로 회원 ID가 지워진 식사는 누구의 것도 아니다. */
    public boolean isOwnedBy(long memberId) {
        return this.memberId != null && this.memberId == memberId;
    }

    public boolean hasPhoto() {
        return photoRecognitionId != null;
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    public List<MealItem> getItems() {
        return List.copyOf(items);
    }

    /** 이 식사의 영양 합. 반올림한 항목 값을 더하며, 음식 목록에 없는 음식은 0이라 합을 늘리지 않는다(Q-MEAL-19). */
    public Nutrition totalNutrition() {
        return items.stream().map(MealItem::nutrition).reduce(Nutrition.ZERO, Nutrition::plus);
    }

    private void apply(
            LocalDateTime eatenAt,
            MealType mealType,
            List<MealItem> items,
            MealPhotoReference photo,
            LocalDateTime now) {
        Objects.requireNonNull(eatenAt, "eatenAt");
        Objects.requireNonNull(mealType, "mealType");
        if (eatenAt.isAfter(now) || !eatenAt.toLocalDate().equals(now.toLocalDate())) {
            throw new MealException.EatenAtOutOfRange();
        }
        if (items == null || items.isEmpty()) {
            throw new MealException.ItemRequired();
        }
        requireCandidates(items, photo);
        this.eatenAt = stored(eatenAt);
        this.mealType = mealType;
        this.items.clear();
        this.items.addAll(items);
        this.updatedAt = now;
    }

    public boolean hasSameContent(LocalDateTime eatenAt, MealType mealType, List<MealItem> items) {
        return this.eatenAt.equals(stored(Objects.requireNonNull(eatenAt, "eatenAt")))
                && this.mealType == mealType
                && this.items.equals(items);
    }

    /** DB 열이 DATETIME(6)이라 마이크로초까지만 보관한다. 첫 응답, 재시도 응답, 같은 순번의 내용 비교가 같은 값을 보게 한다. */
    private static LocalDateTime stored(LocalDateTime eatenAt) {
        return eatenAt.truncatedTo(ChronoUnit.MICROS);
    }

    /**
     * 항목의 (영역, 후보 순번)은 이 식사의 사진 인식에 있는 후보이고, 영역 하나에서는 항목을 하나만 만든다(모델 1.1, S15P31E101-660). 사진이 없거나
     * 인식에 실패했으면 후보를 받지 않는다.
     */
    private void requireCandidates(List<MealItem> items, MealPhotoReference photo) {
        Long given = photo == null ? null : photo.recognitionId();
        if (!Objects.equals(photoRecognitionId, given)) {
            // 조율하는 쪽이 식사의 사진 인식을 읽어 넘기므로 생기지 않는다
            throw new IllegalArgumentException("식사가 가리키는 사진 인식과 다른 사진 인식으로 항목을 확인할 수 없다");
        }
        Set<Integer> regions = new HashSet<>();
        for (MealItem item : items) {
            Objects.requireNonNull(item, "item");
            if (!item.isFromCandidate()) {
                continue;
            }
            int regionNo = item.getCandidateRegionNo();
            if (photo == null || !photo.hasCandidate(regionNo, item.getCandidateRank())) {
                throw new BusinessException(ErrorCode.INVALID_INPUT, "사진 인식에 없는 후보다");
            }
            if (!regions.add(regionNo)) {
                throw new BusinessException(ErrorCode.INVALID_INPUT, "인식 영역 하나에서는 음식을 하나만 기록한다");
            }
        }
    }

    private void requireNotDeleted() {
        if (isDeleted()) {
            throw new MealException.AlreadyDeleted();
        }
    }

    private void requireToday(LocalDateTime now) {
        if (!eatenAt.toLocalDate().equals(now.toLocalDate())) {
            throw new MealException.PastDayLocked();
        }
    }

    private static int validateClientRevision(int clientRevision) {
        if (clientRevision < 1) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "저장 순번은 1 이상이어야 한다");
        }
        return clientRevision;
    }

    private static String validateClientUuid(String clientUuid) {
        if (clientUuid == null || !UUID_FORMAT.matcher(clientUuid).matches()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "식사 UUID는 UUID 형식이어야 한다");
        }
        return clientUuid;
    }
}

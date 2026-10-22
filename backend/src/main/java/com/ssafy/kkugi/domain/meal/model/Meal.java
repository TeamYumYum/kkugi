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
import java.util.List;
import java.util.Objects;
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
        uniqueConstraints =
                @UniqueConstraint(name = "uk_meal_client_uuid", columnNames = "client_uuid"))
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

    @Column(name = "member_id", nullable = false)
    private Long memberId;

    @Column(name = "eaten_at", nullable = false)
    private LocalDateTime eatenAt;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "meal_type", nullable = false, length = 30)
    private MealType mealType;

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
        Meal meal =
                new Meal(clientUuid, memberId, clientRevision, Objects.requireNonNull(now, "now"));
        meal.apply(eatenAt, mealType, items, now);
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
        if (this.memberId != memberId) {
            throw new MealException.ClientUuidConflict();
        }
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
        change(eatenAt, mealType, items, now);
        this.clientRevision = clientRevision;
    }

    /** 오늘 식사의 음식, 양, 식사 구분, 시각을 고친다. 지난 날짜의 식사와 지운 식사는 고칠 수 없다(REQ-MEAL-09). */
    public void change(
            LocalDateTime eatenAt, MealType mealType, List<MealItem> items, LocalDateTime now) {
        requireChangeAllowed(now);
        apply(eatenAt, mealType, items, now);
    }

    /** 음식 목록을 조회하기 전에 수정 가능한 식사인지 확인한다. */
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
            LocalDateTime eatenAt, MealType mealType, List<MealItem> items, LocalDateTime now) {
        Objects.requireNonNull(eatenAt, "eatenAt");
        Objects.requireNonNull(mealType, "mealType");
        if (eatenAt.isAfter(now) || !eatenAt.toLocalDate().equals(now.toLocalDate())) {
            throw new MealException.EatenAtOutOfRange();
        }
        if (items == null || items.isEmpty()) {
            throw new MealException.ItemRequired();
        }
        this.eatenAt = stored(eatenAt);
        this.mealType = mealType;
        this.items.clear();
        this.items.addAll(items);
        this.updatedAt = now;
    }

    private boolean hasSameContent(LocalDateTime eatenAt, MealType mealType, List<MealItem> items) {
        return this.eatenAt.equals(stored(Objects.requireNonNull(eatenAt, "eatenAt")))
                && this.mealType == mealType
                && this.items.equals(items);
    }

    /** DB 열이 DATETIME(6)이라 마이크로초까지만 보관한다. 첫 응답, 재시도 응답, 같은 순번의 내용 비교가 같은 값을 보게 한다. */
    private static LocalDateTime stored(LocalDateTime eatenAt) {
        return eatenAt.truncatedTo(ChronoUnit.MICROS);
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

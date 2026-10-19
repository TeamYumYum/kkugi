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

    private Meal(String clientUuid, long memberId, LocalDateTime now) {
        this.clientUuid = validateClientUuid(clientUuid);
        this.memberId = memberId;
        this.createdAt = now;
    }

    /** 오늘 먹은 식사를 기록한다. 식사한 시각은 오늘 0시부터 지금까지여야 한다(REQ-MEAL-07). */
    public static Meal record(
            String clientUuid,
            long memberId,
            LocalDateTime eatenAt,
            MealType mealType,
            List<MealItem> items,
            LocalDateTime now) {
        Meal meal = new Meal(clientUuid, memberId, Objects.requireNonNull(now, "now"));
        meal.apply(eatenAt, mealType, items, now);
        return meal;
    }

    /** 오늘 식사의 음식, 양, 식사 구분, 시각을 고친다. 지난 날짜의 식사와 지운 식사는 고칠 수 없다(REQ-MEAL-09). */
    public void change(
            LocalDateTime eatenAt, MealType mealType, List<MealItem> items, LocalDateTime now) {
        requireNotDeleted();
        requireToday(now);
        apply(eatenAt, mealType, items, now);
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

    /** 이 식사의 영양 합. 영양이 없는 항목(음식 목록에 없는 음식)은 더하지 않는다. */
    public Nutrition totalNutrition() {
        return items.stream()
                .flatMap(item -> item.nutrition().stream())
                .reduce(Nutrition.ZERO, Nutrition::plus);
    }

    private void apply(
            LocalDateTime eatenAt, MealType mealType, List<MealItem> items, LocalDateTime now) {
        Objects.requireNonNull(eatenAt, "eatenAt");
        Objects.requireNonNull(mealType, "mealType");
        if (eatenAt.isAfter(now) || !eatenAt.toLocalDate().equals(now.toLocalDate())) {
            throw new BusinessException(ErrorCode.MEAL_EATEN_AT_OUT_OF_RANGE);
        }
        if (items == null || items.isEmpty()) {
            throw new BusinessException(ErrorCode.MEAL_ITEM_REQUIRED);
        }
        this.eatenAt = eatenAt;
        this.mealType = mealType;
        this.items.clear();
        this.items.addAll(items);
        this.updatedAt = now;
    }

    private void requireNotDeleted() {
        if (isDeleted()) {
            throw new BusinessException(ErrorCode.MEAL_ALREADY_DELETED);
        }
    }

    private void requireToday(LocalDateTime now) {
        if (!eatenAt.toLocalDate().equals(now.toLocalDate())) {
            throw new BusinessException(ErrorCode.MEAL_PAST_DAY_LOCKED);
        }
    }

    private static String validateClientUuid(String clientUuid) {
        if (clientUuid == null || !UUID_FORMAT.matcher(clientUuid).matches()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "식사 UUID는 UUID 형식이어야 한다");
        }
        return clientUuid;
    }
}

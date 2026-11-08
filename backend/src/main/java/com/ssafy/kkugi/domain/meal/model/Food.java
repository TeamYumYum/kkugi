package com.ssafy.kkugi.domain.meal.model;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 음식 목록의 음식 하나. 외부 원본을 검증한 SQL은 Spring Flyway로 적재하며 앱은 읽기만 한다.
 *
 * <p>created_at·updated_at은 DB 기본값으로 채우므로 매핑하지 않는다.
 */
@Entity
@Table(name = "food")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Food {

    /** 식사 항목의 음식 이름 상한과 같다. 항목이 저장할 때 이 이름을 그대로 보관하기 때문이다. */
    static final int NAME_MAX_LENGTH = MealItem.NAME_MAX_LENGTH;

    static final int SERVING_GRAMS_MAX = FoodAmount.MAX;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 원본 식품코드. 다시 적재할 때 같은 음식을 찾는 키다. */
    @Column(name = "source_id", nullable = false, unique = true, length = 30)
    private String sourceId;

    @Column(name = "name", nullable = false, length = NAME_MAX_LENGTH)
    private String name;

    @Embedded private NutritionPer100g nutritionPer100g;

    /** 음식 목록의 1인분(serving_grams). 근거는 source_metadata.serving_basis에 보관하며, 모르면 null이다. */
    @Column(name = "serving_grams")
    private Integer servingGrams;

    @Column(name = "brand_name", length = 100)
    private String brandName;

    /** Flyway가 적재한 출처를 읽는다. 앱의 저장·수정으로 출처를 바꾸지 않는다. */
    @Column(name = "catalog_source", length = 30, insertable = false, updatable = false)
    private String catalogSource;

    /** 제공 여부. 음식은 지우지 않고 제공을 멈춘다. 식사 항목이 가리키는 행이 남아야 하기 때문이다. */
    @Column(name = "is_active", nullable = false)
    private boolean active;

    /** 원본 ID·이름·영양이 없거나, 이름이 50자를 넘거나, 기준 중량이 1g에서 5000g을 벗어나면 만들 수 없다. */
    public Food(
            String sourceId,
            String name,
            NutritionPer100g nutritionPer100g,
            Integer servingGrams,
            boolean active) {
        if (isBlank(sourceId) || isBlank(name) || nutritionPer100g == null) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT, "음식에는 원본 ID, 이름과 100그램당 영양이 있어야 한다");
        }
        if (name.length() > NAME_MAX_LENGTH) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT, "음식 이름은 " + NAME_MAX_LENGTH + "자 이하여야 한다");
        }
        if (servingGrams != null && (servingGrams < 1 || servingGrams > SERVING_GRAMS_MAX)) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT, "기준 중량은 1g 이상 " + SERVING_GRAMS_MAX + "g 이하여야 한다");
        }
        this.sourceId = sourceId;
        this.name = name;
        this.nutritionPer100g = nutritionPer100g;
        this.servingGrams = servingGrams;
        this.active = active;
    }

    public Food(
            String sourceId,
            String name,
            NutritionPer100g nutritionPer100g,
            Integer servingGrams,
            boolean active,
            String brandName) {
        this(sourceId, name, nutritionPer100g, servingGrams, active);
        if (brandName != null && (brandName.isBlank() || brandName.length() > 100)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "업체명은 1자 이상 100자 이하여야 한다");
        }
        this.brandName = brandName;
    }

    /** 검색에서 업체별 동명 상품을 구별한다. 원본 음식 이름과 지난 식사 이름은 바꾸지 않는다. */
    public String searchName() {
        return brandName == null ? name : name + " [" + brandName + "]";
    }

    /** 양을 추정하지 않는다. 음식 목록의 1인분이 없으면 영양 계산 기준인 100g을 입력 기본값으로 쓴다. */
    public int initialAmountGrams() {
        return servingGrams == null ? 100 : servingGrams;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}

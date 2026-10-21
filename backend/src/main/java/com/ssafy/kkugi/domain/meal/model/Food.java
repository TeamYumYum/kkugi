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
 * 음식 목록의 음식 하나(docs/design/models/meal.md 2장 음식). 운영 데이터 적재는 보류했고 앱은 읽기만 한다. 그래서 고치는 메서드가 없고, 생성자는
 * 테스트 데이터용이다. 같은 규칙을 DB의 NOT NULL·CHECK 제약도 지킨다.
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

    /** 기준 중량. 1회 제공량(그램)이며 사진 인식 후보의 추정한 양으로 쓴다(모델 1.2). */
    @Column(name = "serving_grams", nullable = false)
    private int servingGrams;

    /** 제공 여부. 음식은 지우지 않고 제공을 멈춘다. 식사 항목이 가리키는 행이 남아야 하기 때문이다. */
    @Column(name = "is_active", nullable = false)
    private boolean active;

    /** 원본 ID·이름·영양이 없거나, 이름이 50자를 넘거나, 기준 중량이 1g에서 5000g을 벗어나면 만들 수 없다. */
    public Food(
            String sourceId,
            String name,
            NutritionPer100g nutritionPer100g,
            int servingGrams,
            boolean active) {
        if (isBlank(sourceId) || isBlank(name) || nutritionPer100g == null) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT, "음식에는 원본 ID, 이름과 100그램당 영양이 있어야 한다");
        }
        if (name.length() > NAME_MAX_LENGTH) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT, "음식 이름은 " + NAME_MAX_LENGTH + "자 이하여야 한다");
        }
        if (servingGrams < 1 || servingGrams > SERVING_GRAMS_MAX) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT, "기준 중량은 1g 이상 " + SERVING_GRAMS_MAX + "g 이하여야 한다");
        }
        this.sourceId = sourceId;
        this.name = name;
        this.nutritionPer100g = nutritionPer100g;
        this.servingGrams = servingGrams;
        this.active = active;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}

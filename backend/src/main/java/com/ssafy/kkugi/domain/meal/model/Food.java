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
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 음식 목록의 음식 하나. 공용 음식은 외부 원본을 검증한 SQL을 Spring Flyway로 적재하며 앱은 읽기만 한다. 회원이 만든 개인 음식은 그 회원만 보고
 * 쓴다(S15P31E101-656).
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

    /** 개인 음식의 출처. 공용 목록 재적재는 출처별로만 제공 여부를 바꾸므로 개인 음식에 닿지 않는다. */
    public static final String MEMBER_SOURCE = "MEMBER";

    /** 100그램당 칼로리 상한. 순수 지방이 100그램당 약 900kcal이다. */
    static final int KCAL_PER_100G_MAX = 900;

    /** 탄·단·지 입력의 소수 자리 상한. 받은 뒤 첫째 자리로 반올림하지만, 지나치게 긴 소수는 반올림 계산이 느려 미리 거절한다. */
    static final int MACRO_SCALE_MAX = 6;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 원본 식품코드. 다시 적재할 때 같은 음식을 찾는 키다. 개인 음식은 'MEMBER:' + 폰이 만든 생성 ID로 재시도를 판별한다. */
    @Column(name = "source_id", nullable = false, unique = true, length = 50)
    private String sourceId;

    @Column(name = "name", nullable = false, length = NAME_MAX_LENGTH)
    private String name;

    @Embedded private NutritionPer100g nutritionPer100g;

    /** 음식 목록의 1인분(serving_grams). 근거는 source_metadata.serving_basis에 보관하며, 모르면 null이다. */
    @Column(name = "serving_grams")
    private Integer servingGrams;

    @Column(name = "brand_name", length = 100)
    private String brandName;

    /** 출처. 공용 음식은 Flyway가 적재하고, 앱은 개인 음식을 만들 때만 MEMBER로 쓴다. 수정으로 출처를 바꾸지 않는다. */
    @Column(name = "catalog_source", length = 30, updatable = false)
    private String catalogSource;

    /** 개인 음식을 만든 회원. 공용 음식이거나 만든 회원이 탈퇴했으면 null이다. */
    @Column(name = "owner_member_id")
    private Long ownerMemberId;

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

    /**
     * 회원이 만드는 개인 음식(S15P31E101-656). 1회 섭취량과 그 양의 영양을 받아 100그램당 영양으로 바꾸고, 1회 섭취량을 기준 중량으로 둔다. 칼로리는
     * 필수이고 탄수화물·단백질·지방은 없으면 0이다. 100그램당 900kcal를 넘거나 탄·단·지 합이 1회 섭취량을 넘으면 만들 수 없다.
     */
    public static Food memberOwned(
            long ownerMemberId,
            UUID clientUuid,
            String name,
            Integer servingGrams,
            Integer kcal,
            BigDecimal carbohydrateG,
            BigDecimal proteinG,
            BigDecimal fatG) {
        if (clientUuid == null || servingGrams == null || kcal == null) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT, "개인 음식에는 생성 ID, 1회 섭취량과 칼로리가 있어야 한다");
        }
        if (servingGrams < 1 || servingGrams > SERVING_GRAMS_MAX) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT, "1회 섭취량은 1g 이상 " + SERVING_GRAMS_MAX + "g 이하여야 한다");
        }
        if (kcal < 0) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "칼로리는 0 이상이어야 한다");
        }
        BigDecimal carbohydrate = macro(carbohydrateG);
        BigDecimal protein = macro(proteinG);
        BigDecimal fat = macro(fatG);
        // 100그램당 값으로 바꾸기 전에 비교한다. 반올림 때문에 경계값이 흔들리지 않게 하기 위해서다
        if ((long) kcal * 100 > (long) KCAL_PER_100G_MAX * servingGrams) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT, "100그램당 칼로리는 " + KCAL_PER_100G_MAX + "kcal 이하여야 한다");
        }
        if (carbohydrate.add(protein).add(fat).compareTo(BigDecimal.valueOf(servingGrams)) > 0) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "탄수화물·단백질·지방의 합은 1회 섭취량을 넘을 수 없다");
        }
        Food food =
                new Food(
                        memberSourceId(clientUuid),
                        name == null ? null : name.strip(),
                        new NutritionPer100g(
                                per100g(BigDecimal.valueOf(kcal), servingGrams),
                                per100g(carbohydrate, servingGrams),
                                per100g(protein, servingGrams),
                                per100g(fat, servingGrams)),
                        servingGrams,
                        true);
        food.catalogSource = MEMBER_SOURCE;
        food.ownerMemberId = ownerMemberId;
        return food;
    }

    /** 개인 음식의 원본 ID. 같은 생성 요청을 다시 받았는지 찾을 때 쓴다. */
    public static String memberSourceId(UUID clientUuid) {
        return MEMBER_SOURCE + ":" + clientUuid;
    }

    public boolean isOwnedBy(long memberId) {
        return ownerMemberId != null && ownerMemberId == memberId;
    }

    /**
     * 회원이 자기 개인 음식을 숨긴다. 검색과 새 식사에서 빠지고 지난 식사의 항목은 저장해 둔 값 그대로다. 다시 숨겨도 그대로다. 공용 음식이나 다른 회원의 음식은
     * 있다는 사실을 알리지 않도록 없는 음식과 같이 거절한다.
     */
    public void hideBy(long memberId) {
        if (!isOwnedBy(memberId)) {
            throw new BusinessException(ErrorCode.NOT_FOUND, "음식을 찾을 수 없다");
        }
        this.active = false;
    }

    private static BigDecimal macro(BigDecimal value) {
        if (value == null) {
            return BigDecimal.ZERO;
        }
        if (value.signum() < 0) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "탄수화물·단백질·지방은 0 이상이어야 한다");
        }
        // 반올림보다 먼저 크기와 소수 자리를 본다. 1E+50000000이나 1E-50000000 같은 값은 setScale이 요청 스레드를 수십 초 묶는다.
        // 두 비교는 지수만 보므로 값의 크기와 관계없이 바로 끝난다(S15P31E101-656 리뷰 U1)
        if (value.compareTo(BigDecimal.valueOf(SERVING_GRAMS_MAX)) > 0) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "탄수화물·단백질·지방의 합은 1회 섭취량을 넘을 수 없다");
        }
        if (value.scale() > MACRO_SCALE_MAX) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT,
                    "탄수화물·단백질·지방은 소수 " + MACRO_SCALE_MAX + "자리 이하로 보내야 한다");
        }
        return value.setScale(1, RoundingMode.HALF_UP);
    }

    private static BigDecimal per100g(BigDecimal value, int servingGrams) {
        return value.multiply(BigDecimal.valueOf(100))
                .divide(
                        BigDecimal.valueOf(servingGrams),
                        NutritionPer100g.SCALE,
                        RoundingMode.HALF_UP);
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

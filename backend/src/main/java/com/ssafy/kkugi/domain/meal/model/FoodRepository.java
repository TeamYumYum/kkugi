package com.ssafy.kkugi.domain.meal.model;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** 음식 목록 저장소. 운영 데이터는 생성 마이그레이션 R__meal_food_seed.sql을 Spring Flyway로 적용하며 save는 테스트 데이터 입력에 쓴다. */
public interface FoodRepository extends Repository<Food, Long> {

    Food save(Food food);

    /** 식사 항목이 고른 음식 가운데 제공 중인 것. 없거나 제공을 멈춘 ID는 결과에 없다. */
    List<Food> findByIdInAndActiveTrue(Collection<Long> ids);

    /** 역할 표에 등록한 원본 식품코드의 제공 중인 음식을 찾는다(S15P31E101-583). */
    List<Food> findBySourceIdInAndActiveTrue(Collection<String> sourceIds);

    /** 사진 인식 후보의 이름과 글자가 같은 제공 중인 음식. */
    List<Food> findByActiveTrueAndNameIn(Collection<String> names);

    /** 정확히 같은 인식 이름이 없을 때 일반 공백을 지운 이름으로 제공 중인 음식을 찾는다. */
    @Query("select f from Food f where f.active = true and replace(f.name, ' ', '') in :keys")
    List<Food> findActiveByNameWithoutSpacesIn(@Param("keys") Collection<String> keys);

    /**
     * 공백과 대소문자를 무시하고 이름 또는 업체명으로 찾는다. 이름의 일치 정도를 우선하고 마지막 ID로 페이지 순서를 고정한다.
     *
     * @param keyword 공백을 지우고 소문자로 바꾼 검색어
     * @param prefix {@code !}로 %·_·!를 이스케이프한 뒤 뒤에 %를 붙인 검색어
     * @param pattern {@code !}로 %·_·!를 이스케이프한 뒤 앞뒤에 %를 붙인 검색어
     */
    @Query(
            value =
                    """
            select f from Food f
            where f.active = true
              and (replace(lower(f.name), ' ', '') like :pattern escape '!'
                   or replace(lower(f.brandName), ' ', '') like :pattern escape '!')
            order by case
                       when replace(lower(f.name), ' ', '') = :keyword then 0
                       when replace(lower(f.name), ' ', '') like :prefix escape '!' then 1
                       when replace(lower(f.name), ' ', '') like :pattern escape '!' then 2
                       else 3
                     end asc,
                     case when f.brandName is null then 0 else 1 end asc,
                     length(f.name) asc, f.name asc, f.id asc
            """,
            countQuery =
                    """
            select count(f) from Food f
            where f.active = true
              and (replace(lower(f.name), ' ', '') like :pattern escape '!'
                   or replace(lower(f.brandName), ' ', '') like :pattern escape '!')
            """)
    Page<Food> search(
            @Param("keyword") String keyword,
            @Param("prefix") String prefix,
            @Param("pattern") String pattern,
            Pageable pageable);

    /**
     * 제공 중이고 100g당 최소 칼로리 이상인 음식의 영양 밀도순 후보(S15P31E101-473). 국가표준의 단일 재료가 완성 음식 추천을 대체하지 않도록 식약처와
     * 기존 출처 미지정 행만 쓴다(S15P31E101-544).
     */
    @Query(
            """
            select f from Food f
            where f.active = true and f.nutritionPer100g.kcal >= :minKcal
              and (f.catalogSource is null or f.catalogSource = 'MFDS_FOOD')
            order by ((f.nutritionPer100g.carbohydrateG * :carbohydrate
                     + f.nutritionPer100g.proteinG * :protein
                     + f.nutritionPer100g.fatG * :fat) / f.nutritionPer100g.kcal) desc, f.id asc
            """)
    List<Food> findNutritionCandidates(
            @Param("carbohydrate") int carbohydrate,
            @Param("protein") int protein,
            @Param("fat") int fat,
            @Param("minKcal") int minKcal,
            Pageable pageable);

    /**
     * 제공 중이고 100g당 최소 칼로리 이상인 음식을 탄·단·지 열량 비율이 목표 비율에 가까운 순으로 조회한다. 거리는 세 영양소 열량 비율 차이의 절댓값
     * 합이다(S15P31E101-476). 국가표준 단일 재료의 추천 혼입을 막고 기존 후보를 유지하기 위해 식약처와 출처 미지정 행만 쓴다.
     */
    @Query(
            """
            select f from Food f
            where f.active = true and f.nutritionPer100g.kcal >= :minKcal
              and (f.catalogSource is null or f.catalogSource = 'MFDS_FOOD')
            order by (abs(4 * f.nutritionPer100g.carbohydrateG / f.nutritionPer100g.kcal - :carbohydrate)
                     + abs(4 * f.nutritionPer100g.proteinG / f.nutritionPer100g.kcal - :protein)
                     + abs(9 * f.nutritionPer100g.fatG / f.nutritionPer100g.kcal - :fat)) asc, f.id asc
            """)
    List<Food> findBalancedCandidates(
            @Param("carbohydrate") BigDecimal carbohydrateShare,
            @Param("protein") BigDecimal proteinShare,
            @Param("fat") BigDecimal fatShare,
            @Param("minKcal") int minKcal,
            Pageable pageable);
}

package com.ssafy.kkugi.domain.meal.application;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ssafy.kkugi.domain.meal.model.FoodAmount;
import com.ssafy.kkugi.domain.meal.model.MealItem;
import com.ssafy.kkugi.domain.meal.model.MealType;
import com.ssafy.kkugi.domain.meal.model.Nutrition;
import com.ssafy.kkugi.domain.meal.model.NutritionPer100g;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** 멱등 키에 남길 성공 응답의 직렬화. 식사 항목만 스냅샷하고 사진은 재현하지 않는다. 재시도 응답의 항목·영양은 처음 성공과 같고, 사진 칸은 비어 있을 수 있다. */
@Component
class MealIdempotencySnapshot {

    static final String DELETED = "{\"op\":\"DELETE\"}";

    private final ObjectMapper objectMapper = new ObjectMapper();

    String writeDelete() {
        return DELETED;
    }

    String writeChange(ChangedMeal changed) {
        try {
            return objectMapper.writeValueAsString(toMap(changed));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("멱등 응답을 보관하지 못했다", e);
        }
    }

    ChangedMeal readChange(com.ssafy.kkugi.domain.meal.model.MealIdempotencyKey row) {
        try {
            JsonNode node = objectMapper.readTree(row.getResponseBody());
            List<MealItem> items = new ArrayList<>();
            for (JsonNode item : node.get("items")) {
                items.add(readItem(item));
            }
            JsonNode nutrition = node.get("totalNutrition");
            return new ChangedMeal(
                    node.get("id").asLong(),
                    node.get("clientUuid").asText(),
                    node.get("version").asLong(),
                    LocalDateTime.parse(node.get("eatenAt").asText()),
                    MealType.valueOf(node.get("mealType").asText()),
                    items,
                    new Nutrition(
                            decimal(nutrition, "kcal"),
                            decimal(nutrition, "carbohydrateG"),
                            decimal(nutrition, "proteinG"),
                            decimal(nutrition, "fatG")));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("보관한 멱등 응답을 읽지 못했다", e);
        }
    }

    private static Map<String, Object> toMap(ChangedMeal changed) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("op", "CHANGE");
        root.put("id", changed.id());
        root.put("clientUuid", changed.clientUuid());
        root.put("version", changed.version());
        root.put("eatenAt", changed.eatenAt().toString());
        root.put("mealType", changed.mealType().name());
        List<Map<String, Object>> items = new ArrayList<>();
        for (MealItem item : changed.items()) {
            Map<String, Object> one = new LinkedHashMap<>();
            one.put("foodId", item.getFoodId());
            one.put("foodName", item.getFoodName());
            one.put("grams", item.getAmount().grams());
            one.put("kcal", item.getNutritionPer100g().kcal());
            one.put("carbohydrateG", item.getNutritionPer100g().carbohydrateG());
            one.put("proteinG", item.getNutritionPer100g().proteinG());
            one.put("fatG", item.getNutritionPer100g().fatG());
            one.put("candidateRegionNo", item.getCandidateRegionNo());
            one.put("candidateRank", item.getCandidateRank());
            items.add(one);
        }
        root.put("items", items);
        Map<String, Object> nutrition = new LinkedHashMap<>();
        nutrition.put("kcal", changed.totalNutrition().kcal());
        nutrition.put("carbohydrateG", changed.totalNutrition().carbohydrateG());
        nutrition.put("proteinG", changed.totalNutrition().proteinG());
        nutrition.put("fatG", changed.totalNutrition().fatG());
        root.put("totalNutrition", nutrition);
        return root;
    }

    private static MealItem readItem(JsonNode item) {
        MealItem mealItem;
        if (item.get("foodId").isNull()) {
            mealItem = MealItem.unlisted(item.get("foodName").asText());
        } else {
            mealItem =
                    MealItem.ofFood(
                            item.get("foodId").asLong(),
                            item.get("foodName").asText(),
                            new NutritionPer100g(
                                    decimal(item, "kcal"),
                                    decimal(item, "carbohydrateG"),
                                    decimal(item, "proteinG"),
                                    decimal(item, "fatG")),
                            new FoodAmount(item.get("grams").asInt()));
        }
        if (!item.get("candidateRegionNo").isNull() && !item.get("candidateRank").isNull()) {
            mealItem =
                    mealItem.fromCandidate(
                            item.get("candidateRegionNo").asInt(),
                            item.get("candidateRank").asInt());
        }
        return mealItem;
    }

    private static BigDecimal decimal(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return value == null || value.isNull() ? BigDecimal.ZERO : new BigDecimal(value.asText());
    }
}

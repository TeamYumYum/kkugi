package com.ssafy.kkugi.domain.meal.application;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.ssafy.kkugi.domain.meal.model.FoodAmount;
import com.ssafy.kkugi.domain.meal.model.MealItem;
import com.ssafy.kkugi.domain.meal.model.MealType;
import com.ssafy.kkugi.domain.meal.model.Nutrition;
import com.ssafy.kkugi.domain.meal.model.NutritionPer100g;
import com.ssafy.kkugi.domain.meal.model.RecognitionCandidate;
import com.ssafy.kkugi.domain.meal.model.RecognitionRegion;
import com.ssafy.kkugi.domain.meal.model.RecognitionStatus;
import com.ssafy.kkugi.domain.meal.model.RegionBox;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * 멱등 키에 남길 성공 응답의 직렬화. 식사 항목과 사진을 스냅샷해, 재시도 응답이 처음 성공과 같아지게 한다.
 *
 * <p>사진 주소(presigned URL)는 유효 시간이 있어 남기지 않는다. 읽을 때는 주소 없이 돌려주고, {@link MealIdempotencyService}가 사진
 * 인식의 객체 키로 새로 서명한다. 이 규칙 전에 주소까지 남긴 줄도 남긴 주소를 쓰지 않는다.
 */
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
                            decimal(nutrition, "fatG")),
                    readPhoto(node.get("photo")));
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
        root.put("photo", photoMap(changed.photo()));
        return root;
    }

    private static Map<String, Object> photoMap(MealPhotoView photo) {
        if (photo == null) {
            return null;
        }
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("recognitionId", photo.recognitionId());
        map.put("status", photo.status().name());
        map.put("corrected", photo.corrected());
        List<Map<String, Object>> regions = new ArrayList<>();
        for (RecognitionRegion region : photo.regions()) {
            Map<String, Object> one = new LinkedHashMap<>();
            one.put("regionNo", region.regionNo());
            one.put("box", boxMap(region.box()));
            List<Map<String, Object>> candidates = new ArrayList<>();
            for (RecognitionCandidate candidate : region.candidates()) {
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("rank", candidate.getRank());
                row.put("modelFoodCode", candidate.getModelFoodCode());
                row.put("confidence", candidate.getConfidence());
                row.put("foodId", candidate.getFoodId());
                row.put("foodName", candidate.getFoodName());
                row.put("grams", candidate.getAmount().grams());
                row.put("kcal", candidate.getNutritionPer100g().kcal());
                row.put("carbohydrateG", candidate.getNutritionPer100g().carbohydrateG());
                row.put("proteinG", candidate.getNutritionPer100g().proteinG());
                row.put("fatG", candidate.getNutritionPer100g().fatG());
                candidates.add(row);
            }
            one.put("candidates", candidates);
            regions.add(one);
        }
        map.put("regions", regions);
        return map;
    }

    private static Map<String, Object> boxMap(RegionBox box) {
        if (box == null) {
            return null;
        }
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("x", box.getX());
        map.put("y", box.getY());
        map.put("width", box.getWidth());
        map.put("height", box.getHeight());
        return map;
    }

    private static MealPhotoView readPhoto(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        List<RecognitionRegion> regions = new ArrayList<>();
        for (JsonNode region : node.get("regions")) {
            regions.add(readRegion(region));
        }
        JsonNode corrected = node.get("corrected");
        return new MealPhotoView(
                node.get("recognitionId").asLong(),
                RecognitionStatus.valueOf(node.get("status").asText()),
                regions,
                corrected == null || corrected.isNull() ? null : corrected.asBoolean(),
                null);
    }

    private static RecognitionRegion readRegion(JsonNode region) {
        JsonNode boxNode = region.get("box");
        RegionBox box = null;
        if (boxNode != null && !boxNode.isNull()) {
            box =
                    RegionBox.of(
                            decimal(boxNode, "x"),
                            decimal(boxNode, "y"),
                            decimal(boxNode, "width"),
                            decimal(boxNode, "height"));
        }
        List<RecognitionCandidate> candidates = new ArrayList<>();
        for (JsonNode candidate : region.get("candidates")) {
            candidates.add(readCandidate(candidate));
        }
        return new RecognitionRegion(region.get("regionNo").asInt(), box, candidates);
    }

    private static RecognitionCandidate readCandidate(JsonNode candidate) {
        JsonNode foodId = candidate.get("foodId");
        return RecognitionCandidate.fromStored(
                candidate.get("rank").asInt(),
                candidate.get("modelFoodCode").asText(),
                decimal(candidate, "confidence"),
                foodId == null || foodId.isNull() ? null : foodId.asLong(),
                candidate.get("foodName").asText(),
                new FoodAmount(candidate.get("grams").asInt()),
                new NutritionPer100g(
                        decimal(candidate, "kcal"),
                        decimal(candidate, "carbohydrateG"),
                        decimal(candidate, "proteinG"),
                        decimal(candidate, "fatG")));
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

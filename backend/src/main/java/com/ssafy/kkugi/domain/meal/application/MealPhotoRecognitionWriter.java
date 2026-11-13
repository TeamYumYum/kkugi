package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.application.FoodPhotoRecognizer.Box;
import com.ssafy.kkugi.domain.meal.application.FoodPhotoRecognizer.Failed;
import com.ssafy.kkugi.domain.meal.application.FoodPhotoRecognizer.Recognized;
import com.ssafy.kkugi.domain.meal.application.FoodPhotoRecognizer.RecognizedFood;
import com.ssafy.kkugi.domain.meal.application.FoodPhotoRecognizer.RecognizedRegion;
import com.ssafy.kkugi.domain.meal.model.Food;
import com.ssafy.kkugi.domain.meal.model.FoodRepository;
import com.ssafy.kkugi.domain.meal.model.MealPhoto;
import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognition;
import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognitionRepository;
import com.ssafy.kkugi.domain.meal.model.RecognitionCandidate;
import com.ssafy.kkugi.domain.meal.model.RecognitionFailure;
import com.ssafy.kkugi.domain.meal.model.RecognitionModel;
import com.ssafy.kkugi.domain.meal.model.RecognitionRegion;
import com.ssafy.kkugi.domain.meal.model.RegionBox;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 인식 결과를 사진 인식으로 만들어 저장하는 짧은 트랜잭션. 인식 서버 호출은 {@link MealPhotoRecognitionService}가 이 트랜잭션 밖에서 마친다.
 * 인식을 기다리는 동안 DB 연결을 잡지 않기 위해서다(플랜 D12).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class MealPhotoRecognitionWriter {

    private final FoodRepository foodRepository;
    private final MealPhotoRecognitionRepository repository;

    /**
     * 사진과 인식 결과를 함께 저장한다. 인식 결과가 계약(영역 번호 1..n, 영역마다 후보 1~3개와 순위 1..n, 서로 다른 이름 등)을 어기면 사진은 남기고
     * {@code INVALID_RESPONSE} 실패로 저장한다.
     */
    @Transactional
    public MealPhotoRecognition record(
            long memberId, MealPhoto photo, FoodPhotoRecognizer.Result result) {
        MealPhotoRecognition recognition =
                switch (result) {
                    case Failed failed ->
                            MealPhotoRecognition.failed(memberId, photo, failed.reason());
                    case Recognized recognized -> recognized(memberId, photo, recognized);
                };
        return repository.save(recognition);
    }

    private MealPhotoRecognition recognized(long memberId, MealPhoto photo, Recognized result) {
        try {
            Map<String, Food> catalog =
                    catalog(result.regions().stream().flatMap(r -> r.foods().stream()).toList());
            List<RecognitionRegion> regions =
                    result.regions().stream().map(region -> region(region, catalog)).toList();
            RecognitionModel model =
                    new RecognitionModel(
                            result.modelName(), result.modelVersion(), result.modelStage());
            return MealPhotoRecognition.recognized(memberId, photo, model, regions);
        } catch (IllegalArgumentException e) {
            log.warn("사진 인식 응답이 계약에 맞지 않는다: {}", e.getMessage());
            return MealPhotoRecognition.failed(
                    memberId, photo, RecognitionFailure.INVALID_RESPONSE);
        }
    }

    /** 정확히 같은 이름을 우선하고, 없으면 공백을 지운 이름으로 제공 중인 음식을 찾는다(모델 1.1). */
    private Map<String, Food> catalog(List<RecognizedFood> foods) {
        List<String> names =
                foods.stream().map(RecognizedFood::name).filter(Objects::nonNull).toList();
        if (names.isEmpty()) {
            return Map.of();
        }
        Map<String, Food> catalog =
                foodRepository.findByActiveTrueAndNameIn(names).stream()
                        .collect(
                                Collectors.toMap(
                                        Food::getName,
                                        Function.identity(),
                                        MealPhotoRecognitionWriter::preferredFood,
                                        HashMap::new));
        List<String> unmatched = names.stream().filter(name -> !catalog.containsKey(name)).toList();
        if (!unmatched.isEmpty()) {
            List<String> keys =
                    unmatched.stream()
                            .map(MealPhotoRecognitionWriter::comparisonKey)
                            .distinct()
                            .toList();
            Map<String, Food> fallback =
                    foodRepository.findActiveByNameWithoutSpacesIn(keys).stream()
                            .collect(
                                    Collectors.toMap(
                                            food -> food.getName().replace(" ", ""),
                                            Function.identity(),
                                            MealPhotoRecognitionWriter::preferredFood));
            for (String name : unmatched) {
                Food matched = fallback.get(comparisonKey(name));
                if (matched != null) {
                    catalog.put(name, matched);
                }
            }
        }
        return catalog;
    }

    private static String comparisonKey(String name) {
        return name.replaceAll("(?U)\\s", "");
    }

    /** 일반 이름은 브랜드가 없는 대표 음식을 우선한다. 그 밖의 동률은 기존 ID순을 유지한다. */
    private static Food preferredFood(Food a, Food b) {
        if ((a.getBrandName() == null) != (b.getBrandName() == null)) {
            return a.getBrandName() == null ? a : b;
        }
        return a.getId() < b.getId() ? a : b;
    }

    private static RecognitionRegion region(RecognizedRegion region, Map<String, Food> catalog) {
        Box box = region.box();
        return new RecognitionRegion(
                region.regionNo(),
                box == null ? null : RegionBox.of(box.x(), box.y(), box.width(), box.height()),
                region.foods().stream()
                        .map(food -> candidate(food, catalog.get(food.name())))
                        .toList());
    }

    private static RecognitionCandidate candidate(RecognizedFood food, Food listed) {
        if (listed == null) {
            return RecognitionCandidate.unlisted(
                    food.rank(), food.code(), food.confidence(), food.name());
        }
        return RecognitionCandidate.listed(food.rank(), food.code(), food.confidence(), listed);
    }
}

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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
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
    private final PhotoLabelFoods labelFoods;

    /**
     * 사진과 인식 결과를 함께 저장한다. 인식 결과가 계약(영역 번호 1..n, 영역마다 후보 1~3개와 순위 1..n, 서로 다른 이름 등)을 어기면 사진은 남기고
     * {@code INVALID_RESPONSE} 실패로 저장한다. 요청 식별 값이 있으면 함께 저장한다.
     *
     * @param clientUuid 폰이 사진마다 만든 요청 식별 값. 없을 수 있다
     * @throws org.springframework.dao.DataIntegrityViolationException 같은 요청 식별 값의 사진 인식이 이미 있으면
     */
    @Transactional
    public MealPhotoRecognition record(
            long memberId, UUID clientUuid, MealPhoto photo, FoodPhotoRecognizer.Result result) {
        MealPhotoRecognition recognition =
                switch (result) {
                    case Failed failed ->
                            MealPhotoRecognition.failed(memberId, photo, failed.reason());
                    case Recognized recognized -> recognized(memberId, photo, recognized);
                };
        if (clientUuid != null) {
            recognition.requestedAs(clientUuid);
        }
        return repository.save(recognition);
    }

    private MealPhotoRecognition recognized(long memberId, MealPhoto photo, Recognized result) {
        try {
            RecognitionModel model =
                    new RecognitionModel(
                            result.modelName(), result.modelVersion(), result.modelStage());
            // 대응으로 뒤 후보를 빼기 전에 인식 서버가 보낸 이름 그대로 계약을 검사한다. 빠지는 후보의 위반이 가려지지 않게 하기 위해서다.
            MealPhotoRecognition.recognized(
                    memberId, photo, model, regions(result, new HashMap<>()));
            Map<String, Food> catalog =
                    catalog(result.regions().stream().flatMap(r -> r.foods().stream()).toList());
            return MealPhotoRecognition.recognized(
                    memberId, photo, model, regions(result, catalog));
        } catch (IllegalArgumentException e) {
            log.warn("사진 인식 응답이 계약에 맞지 않는다: {}", e.getMessage());
            return MealPhotoRecognition.failed(
                    memberId, photo, RecognitionFailure.INVALID_RESPONSE);
        }
    }

    /**
     * 정확히 같은 이름을 우선하고, 없으면 공백을 지운 이름으로 제공 중인 음식을 찾는다(모델 1.1). 그래도 없으면 라벨 대응표의 같은 뜻 음식을 쓴다
     * (S15P31E101-688).
     */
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
        mapLabels(names, catalog);
        return catalog;
    }

    /** 이름으로 찾지 못한 인식 이름을 대응표의 원본 식품코드로 제공 중인 공용 음식에 잇는다. */
    private void mapLabels(List<String> names, Map<String, Food> catalog) {
        Map<String, String> sourceIds = new HashMap<>();
        for (String name : names) {
            if (!catalog.containsKey(name)) {
                labelFoods.sourceIdOf(name).ifPresent(sourceId -> sourceIds.put(name, sourceId));
            }
        }
        if (sourceIds.isEmpty()) {
            return;
        }
        Map<String, Food> bySourceId =
                foodRepository
                        .findBySourceIdInAndActiveTrue(Set.copyOf(sourceIds.values()))
                        .stream()
                        .collect(Collectors.toMap(Food::getSourceId, Function.identity()));
        sourceIds.forEach(
                (name, sourceId) -> {
                    Food mapped = bySourceId.get(sourceId);
                    if (mapped != null) {
                        catalog.put(name, mapped);
                    }
                });
    }

    private static String comparisonKey(String name) {
        return PhotoLabelFoods.comparisonKey(name);
    }

    /** 일반 이름은 브랜드가 없는 대표 음식을 우선한다. 그 밖의 동률은 기존 ID순을 유지한다. */
    private static Food preferredFood(Food a, Food b) {
        if ((a.getBrandName() == null) != (b.getBrandName() == null)) {
            return a.getBrandName() == null ? a : b;
        }
        return a.getId() < b.getId() ? a : b;
    }

    private static List<RecognitionRegion> regions(Recognized result, Map<String, Food> catalog) {
        return result.regions().stream().map(region -> region(region, catalog)).toList();
    }

    private static RecognitionRegion region(RecognizedRegion region, Map<String, Food> catalog) {
        Box box = region.box();
        return new RecognitionRegion(
                region.regionNo(),
                box == null ? null : RegionBox.of(box.x(), box.y(), box.width(), box.height()),
                candidates(region.foods(), catalog));
    }

    /**
     * 서로 다른 인식 이름이 대응 끝에 앞 순위 후보와 같은 음식 이름이 되면 뒤 후보를 빼고 순위를 당긴다(S15P31E101-688). 대응표는 여러 라벨이 한 음식을
     * 가리킬 수 있어서, 빼지 않으면 한 영역의 후보 이름 중복으로 인식 전체가 실패하기 때문이다. 모델이 같은 이름을 두 번 보낸 응답은 그대로 두어 계약 위반으로
     * 남긴다.
     */
    private static List<RecognitionCandidate> candidates(
            List<RecognizedFood> foods, Map<String, Food> catalog) {
        Set<String> recognizedNames = new HashSet<>();
        Set<String> candidateNames = new HashSet<>();
        List<RecognitionCandidate> candidates = new ArrayList<>();
        int skipped = 0;
        for (RecognizedFood food : foods) {
            Food listed = catalog.get(food.name());
            String candidateName = listed == null ? food.name() : listed.getName();
            boolean newName = recognizedNames.add(food.name());
            if (newName && !candidateNames.add(candidateName)) {
                skipped++;
                continue;
            }
            candidates.add(candidate(food, food.rank() - skipped, listed));
        }
        return candidates;
    }

    private static RecognitionCandidate candidate(RecognizedFood food, int rank, Food listed) {
        if (listed == null) {
            return RecognitionCandidate.unlisted(rank, food.code(), food.confidence(), food.name());
        }
        return RecognitionCandidate.listed(rank, food.code(), food.confidence(), listed);
    }
}

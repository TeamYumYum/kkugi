package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.application.FoodPhotoRecognizer.Failed;
import com.ssafy.kkugi.domain.meal.application.FoodPhotoRecognizer.Recognized;
import com.ssafy.kkugi.domain.meal.application.FoodPhotoRecognizer.RecognizedFood;
import com.ssafy.kkugi.domain.meal.model.Food;
import com.ssafy.kkugi.domain.meal.model.FoodRepository;
import com.ssafy.kkugi.domain.meal.model.MealPhoto;
import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognition;
import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognitionRepository;
import com.ssafy.kkugi.domain.meal.model.RecognitionCandidate;
import com.ssafy.kkugi.domain.meal.model.RecognitionFailure;
import com.ssafy.kkugi.domain.meal.model.RecognitionModel;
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
     * 사진과 인식 결과를 함께 저장한다. 인식 결과가 계약(후보 1~3개, 순위 1..n, 서로 다른 이름 등)을 어기면 사진은 남기고 {@code
     * INVALID_RESPONSE} 실패로 저장한다.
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
            Map<String, Food> catalog = catalog(result.foods());
            List<RecognitionCandidate> candidates =
                    result.foods().stream()
                            .map(food -> candidate(food, catalog.get(food.name())))
                            .toList();
            RecognitionModel model =
                    new RecognitionModel(
                            result.modelName(), result.modelVersion(), result.modelStage());
            return MealPhotoRecognition.recognized(memberId, photo, model, candidates);
        } catch (IllegalArgumentException e) {
            log.warn("사진 인식 응답이 계약에 맞지 않는다: {}", e.getMessage());
            return MealPhotoRecognition.failed(
                    memberId, photo, RecognitionFailure.INVALID_RESPONSE);
        }
    }

    /** 인식된 이름과 글자가 정확히 같은 제공 중인 음식(모델 1.1). 업체 없는 대표 음식을 우선하고, 남은 동률은 ID가 작은 쪽을 쓴다. */
    private Map<String, Food> catalog(List<RecognizedFood> foods) {
        List<String> names =
                foods.stream().map(RecognizedFood::name).filter(Objects::nonNull).toList();
        if (names.isEmpty()) {
            return Map.of();
        }
        return foodRepository.findByActiveTrueAndNameIn(names).stream()
                .collect(
                        Collectors.toMap(
                                Food::getName,
                                Function.identity(),
                                MealPhotoRecognitionWriter::preferredFood));
    }

    /** 일반 이름은 브랜드가 없는 대표 음식을 우선한다. 그 밖의 동률은 기존 ID순을 유지한다. */
    private static Food preferredFood(Food a, Food b) {
        if ((a.getBrandName() == null) != (b.getBrandName() == null)) {
            return a.getBrandName() == null ? a : b;
        }
        return a.getId() < b.getId() ? a : b;
    }

    private static RecognitionCandidate candidate(RecognizedFood food, Food listed) {
        if (listed == null) {
            return RecognitionCandidate.unlisted(
                    food.rank(), food.code(), food.confidence(), food.name());
        }
        return RecognitionCandidate.listed(food.rank(), food.code(), food.confidence(), listed);
    }
}

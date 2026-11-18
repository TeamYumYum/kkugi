package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.model.FoodRepository;
import com.ssafy.kkugi.domain.meal.model.Meal;
import com.ssafy.kkugi.domain.meal.model.MealItem;
import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognition;
import com.ssafy.kkugi.domain.meal.model.MealPhotoRecognitionRepository;
import com.ssafy.kkugi.domain.meal.model.MealRepository;
import com.ssafy.kkugi.domain.meal.model.RecognitionStatus;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Admin 공개 조회(docs/design/models/meal.md 6장 "Admin 공개 조회 계약", REQ-ADMIN-03·04). 검수할 예측·수정 쌍을 사진 인식과
 * 그것을 가리키는 식사로 조립한다.
 *
 * <p>검수 대상은 인식에 성공한 사진 인식 가운데, 그것을 가리키는 식사가 있고(지운 식사 포함) 식사한 한국 날짜가 오늘보다 이전인 것이다(Q-ADMIN-15). 대상이
 * 아니면 결과를 주지 않는다. 이 서비스는 회원을 확인하지 않으므로, 부르는 쪽이 ADMIN 역할을 먼저 확인한다.
 *
 * <p>수정 여부는 저장하지 않고 조회할 때 계산하므로, 목록은 기간과 모델 버전에 맞는 쌍을 모두 읽어 메모리에서 거르고 나눈다. 데모 규모(수천 건 이하)를 전제로
 * 한다(모델 6장 남은 미결).
 */
@Service
public class MealCorrectionPairQueryService {

    private static final Comparator<CorrectionPairView> LATEST_FIRST =
            Comparator.comparing(CorrectionPairView::eatenAt)
                    .thenComparingLong(CorrectionPairView::photoRecognitionId)
                    .reversed();

    private final MealRepository mealRepository;
    private final MealPhotoRecognitionRepository recognitionRepository;
    private final FoodRepository foodRepository;
    private final MealPhotoUrls photoUrls;
    private final Clock clock;

    @Autowired
    public MealCorrectionPairQueryService(
            MealRepository mealRepository,
            MealPhotoRecognitionRepository recognitionRepository,
            FoodRepository foodRepository,
            MealPhotoUrls photoUrls) {
        this(
                mealRepository,
                recognitionRepository,
                foodRepository,
                photoUrls,
                Clock.system(MealQueryService.SEOUL));
    }

    MealCorrectionPairQueryService(
            MealRepository mealRepository,
            MealPhotoRecognitionRepository recognitionRepository,
            FoodRepository foodRepository,
            MealPhotoUrls photoUrls,
            Clock clock) {
        this.mealRepository = mealRepository;
        this.recognitionRepository = recognitionRepository;
        this.foodRepository = foodRepository;
        this.photoUrls = photoUrls;
        this.clock = clock;
    }

    /**
     * 조건에 맞는 검수 대상의 한 페이지. {@code excludedIds}의 사진 인식(이미 검수한 쌍)은 빼고 센다. 식사한 시각의 최신순이며 같은 시각은 사진 인식
     * ID의 역순이다. 마지막 페이지를 넘으면 빈 목록과 전체 수를 돌려준다.
     *
     * @throws BusinessException page가 음수이거나 size가 1보다 작으면 {@code INVALID_INPUT}
     */
    @Transactional(readOnly = true)
    public CorrectionPairPage findPairs(
            CorrectionPairFilter filter, Collection<Long> excludedIds, int page, int size) {
        if (page < 0 || size < 1) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "page는 0 이상, size는 1 이상이다");
        }
        LocalDateTime todayStart = todayStart();
        LocalDateTime from =
                (filter.from() == null ? MealQueryService.QUERYABLE_FROM : filter.from())
                        .atStartOfDay();
        LocalDateTime to =
                filter.to() == null || !filter.to().plusDays(1).atStartOfDay().isBefore(todayStart)
                        ? todayStart
                        : filter.to().plusDays(1).atStartOfDay();
        if (!from.isBefore(to)) {
            return new CorrectionPairPage(List.of(), page, size, 0);
        }
        Set<Long> excluded = new HashSet<>(excludedIds);
        List<Meal> meals =
                mealRepository.findPhotoMealsByEatenAtRange(from, to).stream()
                        .filter(meal -> !excluded.contains(meal.getPhotoRecognitionId()))
                        .toList();
        if (meals.isEmpty()) {
            return new CorrectionPairPage(List.of(), page, size, 0);
        }
        Map<Long, MealPhotoRecognition> recognitions =
                recognitionRepository
                        .findRecognizedByIdIn(
                                meals.stream().map(Meal::getPhotoRecognitionId).toList(),
                                filter.modelVersion(),
                                RecognitionStatus.RECOGNIZED)
                        .stream()
                        .collect(
                                Collectors.toMap(MealPhotoRecognition::getId, Function.identity()));
        Set<Long> personalFoodIds =
                personalFoodIds(
                        meals.stream()
                                .filter(
                                        meal ->
                                                recognitions.containsKey(
                                                        meal.getPhotoRecognitionId()))
                                .toList());
        List<CorrectionPairView> matched =
                meals.stream()
                        .filter(meal -> recognitions.containsKey(meal.getPhotoRecognitionId()))
                        .map(
                                meal ->
                                        CorrectionPairView.of(
                                                recognitions.get(meal.getPhotoRecognitionId()),
                                                meal,
                                                personalFoodIds))
                        .filter(filter::matches)
                        .sorted(LATEST_FIRST)
                        .toList();
        long offset = (long) page * size;
        List<CorrectionPairView> content =
                offset >= matched.size()
                        ? List.of()
                        : matched
                                .subList(
                                        (int) offset, (int) Math.min(offset + size, matched.size()))
                                .stream()
                                .map(
                                        view ->
                                                withPhotoUrl(
                                                        view,
                                                        recognitions.get(
                                                                view.photoRecognitionId())))
                                .toList();
        return new CorrectionPairPage(content, page, size, matched.size());
    }

    /** 검수 대상인 쌍 하나. 대상이 아니면(오늘 식사, 인식 실패, 식사 없음, 없는 ID) 비어 있다. */
    @Transactional(readOnly = true)
    public Optional<CorrectionPairView> findPair(long photoRecognitionId) {
        return targetMeal(photoRecognitionId)
                .flatMap(
                        meal ->
                                recognitionRepository
                                        .findRecognizedById(
                                                photoRecognitionId, RecognitionStatus.RECOGNIZED)
                                        .map(
                                                recognition ->
                                                        withPhotoUrl(
                                                                CorrectionPairView.of(
                                                                        recognition,
                                                                        meal,
                                                                        personalFoodIds(
                                                                                List.of(meal))),
                                                                recognition)));
    }

    /** 페이지에 담을 쌍에만 사진 주소를 붙인다. 주소를 만들려면 사진을 읽어야 하기 때문이다. */
    private CorrectionPairView withPhotoUrl(
            CorrectionPairView view, MealPhotoRecognition recognition) {
        return view.withPhotoUrl(photoUrls.of(recognition.getPhoto()));
    }

    /** 식사 항목의 음식 가운데 회원 개인 음식의 ID. 음식 목록에 없는 항목은 보지 않는다. */
    private Set<Long> personalFoodIds(List<Meal> meals) {
        Set<Long> foodIds =
                meals.stream()
                        .flatMap(meal -> meal.getItems().stream())
                        .map(MealItem::getFoodId)
                        .filter(Objects::nonNull)
                        .collect(Collectors.toSet());
        return foodIds.isEmpty() ? Set.of() : Set.copyOf(foodRepository.findPersonalIdsIn(foodIds));
    }

    private Optional<Meal> targetMeal(long photoRecognitionId) {
        LocalDateTime todayStart = todayStart();
        return mealRepository
                .findByPhotoRecognitionId(photoRecognitionId)
                .filter(meal -> meal.getEatenAt().isBefore(todayStart));
    }

    private LocalDateTime todayStart() {
        return LocalDate.now(clock).atStartOfDay();
    }
}

package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.domain.meal.model.Meal;
import com.ssafy.kkugi.domain.meal.model.MealRepository;
import com.ssafy.kkugi.domain.meal.model.Nutrition;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 식사 조회(REQ-MEAL-08). 회원은 자기 식사만 본다(REQ-NF-02). 지운 식사는 목록, 합계, 상세에서 빠진다. */
@Service
public class MealQueryService {

    /** 제품의 하루는 한국 시간이다(REQ-NF-06). 앱의 인증용 Clock 빈은 UTC라 쓰지 않는다. */
    static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    /** 조회할 수 있는 날짜. MySQL DATETIME이 담는 범위이고, 상한은 다음 날 0시가 그 안에 들도록 하루 당겼다. */
    static final LocalDate QUERYABLE_FROM = LocalDate.of(1000, 1, 1);

    static final LocalDate QUERYABLE_TO = LocalDate.of(9999, 12, 30);

    private final MealRepository mealRepository;
    private final MealPhotoLookup photoLookup;
    private final Clock clock;

    /** Growth용 공개 조회다. 본인의 지우지 않은 식사에서 항목별 반올림을 마친 단백질을 g으로 합산한다. */
    @Transactional(readOnly = true)
    public BigDecimal totalProteinG(long memberId) {
        return mealRepository.findActiveByMemberId(memberId).stream()
                .map(meal -> meal.totalNutrition().proteinG())
                .reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /**
     * Growth 보상 대사용 공개 조회다(S15P31E101-804). {@code [from, to)}에 처음 저장된 식사가 있는 회원 ID를 오름차순으로 돌려준다.
     * 저장 시각은 한국 시간이다.
     */
    @Transactional(readOnly = true)
    public List<Long> memberIdsRecordedBetween(LocalDateTime from, LocalDateTime to) {
        return mealRepository.findMemberIdsCreatedBetween(from, to);
    }

    @Autowired
    public MealQueryService(MealRepository mealRepository, MealPhotoLookup photoLookup) {
        this(mealRepository, photoLookup, Clock.system(SEOUL));
    }

    MealQueryService(MealRepository mealRepository, MealPhotoLookup photoLookup, Clock clock) {
        this.mealRepository = mealRepository;
        this.photoLookup = photoLookup;
        this.clock = clock;
    }

    /** 자기의 지우지 않은 식사 하나. 다른 회원의 식사, 지운 식사, 없는 식사는 존재를 드러내지 않고 모두 404다(API 규약 5장). */
    @Transactional(readOnly = true)
    public MealDetailView getMeal(long memberId, long mealId) {
        return mealRepository
                .findActiveByIdAndMemberId(mealId, memberId)
                .map(meal -> MealDetailView.from(meal, photoLookup.photoOf(meal)))
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
    }

    /** Coaching용 공개 조회. 목록과 같은 합계 규칙으로 한국 날짜의 섭취 칼로리를 반환한다. */
    @Transactional(readOnly = true)
    public int dailyIntakeKcal(long memberId, LocalDate date) {
        return getDailyMeals(memberId, date).totalNutrition().kcal().intValueExact();
    }

    /** 한국 시각 from 이상 다음 날 0시 미만의 지우지 않은 식사 여부다(REQ-COACH-08, S15P31E101-473). */
    @Transactional(readOnly = true)
    public boolean hasMealEatenAtOrAfter(long memberId, LocalDateTime from) {
        return !mealRepository
                .findActiveByMemberIdAndEatenAtRange(
                        memberId, from, from.toLocalDate().plusDays(1).atStartOfDay())
                .isEmpty();
    }

    /**
     * Coaching 추천 배치용 공개 조회. 여러 회원의 하루 섭취를 쿼리 한 번으로 읽는다. 그날 지우지 않은 식사가 없는 회원은 결과에서 빠진다. 칼로리는 {@link
     * #dailyNutritionTotals}와 같다.
     */
    @Transactional(readOnly = true)
    public List<MemberDailyIntakeView> dailyIntakes(Collection<Long> memberIds, LocalDate date) {
        return mealRepository
                .sumActiveByMemberIdsAndEatenAtRange(
                        memberIds, date.atStartOfDay(), date.plusDays(1).atStartOfDay())
                .stream()
                .map(
                        intake ->
                                new MemberDailyIntakeView(
                                        intake.memberId(),
                                        intake.kcal().intValueExact(),
                                        intake.lastEatenAt()))
                .toList();
    }

    /** 먹은 날짜가 한국 날짜 date인 지우지 않은 카드 기록 여부다. */
    @Transactional(readOnly = true)
    public boolean hasLastMealCardMeal(long memberId, LocalDate date) {
        return mealRepository
                .findActiveByMemberIdAndEatenAtRange(
                        memberId, date.atStartOfDay(), date.plusDays(1).atStartOfDay())
                .stream()
                .anyMatch(Meal::isFromLastMealCard);
    }

    /**
     * Coaching 주간 리포트용 공개 조회(S15P31E101-460 D1). {@code from}부터 {@code to}까지 날짜마다 하루 합계를 하나씩 돌려준다.
     * 기록이 없는 날도 식사 수 0과 0 합계로 들어간다. 합계 규칙은 하루 목록과 같다. 기간이 거꾸로이거나 조회할 수 있는 범위 밖이면 400
     * INVALID_INPUT이다.
     */
    @Transactional(readOnly = true)
    public List<DailyNutritionView> dailyNutritionTotals(
            long memberId, LocalDate from, LocalDate to) {
        if (from.isAfter(to) || from.isBefore(QUERYABLE_FROM) || to.isAfter(QUERYABLE_TO)) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "기간이 올바르지 않다");
        }
        List<Meal> found =
                mealRepository.findActiveByMemberIdAndEatenAtRange(
                        memberId, from.atStartOfDay(), to.plusDays(1).atStartOfDay());
        Map<LocalDate, List<Meal>> byDate =
                found.stream()
                        .collect(Collectors.groupingBy(meal -> meal.getEatenAt().toLocalDate()));
        List<DailyNutritionView> days = new ArrayList<>();
        for (LocalDate date = from; !date.isAfter(to); date = date.plusDays(1)) {
            List<Meal> meals = byDate.getOrDefault(date, List.of());
            Nutrition total =
                    meals.stream()
                            .map(Meal::totalNutrition)
                            .reduce(Nutrition.ZERO, Nutrition::plus);
            days.add(
                    new DailyNutritionView(
                            date,
                            meals.size(),
                            total.kcal().intValueExact(),
                            total.carbohydrateG(),
                            total.proteinG(),
                            total.fatG()));
        }
        return days;
    }

    /**
     * 식사한 시각의 한국 날짜가 {@code date}인 자기 식사와 하루 합계. 기록이 없으면 빈 목록과 0 합계다. 조회할 수 있는 범위 밖의 날짜는 400
     * INVALID_INPUT이다. 기준 시각은 읽기 직전의 서버 한국 시각이라, 폰은 시계와 관계없이 "언제 기준인지"를 보여 줄 수 있다(모델 6장).
     */
    @Transactional(readOnly = true)
    public DailyMealsView getDailyMeals(long memberId, LocalDate date) {
        if (date.isBefore(QUERYABLE_FROM) || date.isAfter(QUERYABLE_TO)) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT, "date: 1000-01-01부터 9999-12-30까지 조회할 수 있다");
        }
        OffsetDateTime asOf = OffsetDateTime.now(clock);
        List<Meal> found =
                mealRepository.findActiveByMemberIdAndEatenAtRange(
                        memberId, date.atStartOfDay(), date.plusDays(1).atStartOfDay());
        Function<Meal, MealPhotoView> photos = photoLookup.photosOf(memberId, found);
        List<MealDetailView> meals =
                found.stream().map(meal -> MealDetailView.from(meal, photos.apply(meal))).toList();
        return DailyMealsView.of(date, meals, asOf);
    }
}

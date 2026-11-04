package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.LastMealRecommendationRepository;
import com.ssafy.kkugi.domain.meal.application.MealQueryService;
import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import com.ssafy.kkugi.global.properties.LastMealProperties;
import java.time.LocalDate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 자기 추천을 조회하며 식사 삭제를 숨김 여부에 반영한다(S15P31E101-476 D8). */
@Service
@RequiredArgsConstructor
public class LastMealRecommendationQueryService {
    private final LastMealRecommendationRepository recommendations;
    private final MealQueryService meals;
    private final LastMealProperties properties;
    private final CoachingToday today;

    @Transactional(readOnly = true)
    public LastMealView get(long memberId, LocalDate date) {
        var asOf = today.now();
        if (date.isAfter(asOf.toLocalDate())) throw new BusinessException(ErrorCode.INVALID_INPUT);
        boolean hidden = meals.hasMealEatenAtOrAfter(memberId, date.atTime(properties.startTime()));
        return recommendations
                .findByMemberIdAndRecommendationDate(memberId, date)
                .map(
                        r ->
                                new LastMealView(
                                        switch (r.getStatus()) {
                                            case RECOMMENDED -> LastMealView.Status.RECOMMENDED;
                                            case GOAL_MET -> LastMealView.Status.GOAL_MET;
                                            case RETRY_PENDING, UNAVAILABLE ->
                                                    LastMealView.Status.UNAVAILABLE;
                                        },
                                        hidden
                                                || meals.hasMealRecordedSince(
                                                        memberId, date, r.getCreatedAt()),
                                        r.getItem(),
                                        r.getBasis(),
                                        asOf))
                .orElseGet(
                        () ->
                                new LastMealView(
                                        LastMealView.Status.NOT_READY, hidden, null, null, asOf));
    }
}

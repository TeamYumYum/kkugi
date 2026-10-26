package com.ssafy.kkugi.domain.meal.application;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Locale;

/**
 * Admin 검수 목록의 거르기 조건(docs/design/models/meal.md 6장, REQ-ADMIN-03). 모든 값은 없을 수 있고, 없으면 그 조건으로 거르지
 * 않는다.
 *
 * @param from 식사한 한국 날짜의 시작(포함)
 * @param to 식사한 한국 날짜의 끝(포함)
 * @param corrected 회원이 고쳤는지. 없으면 둘 다
 * @param foodName 후보나 지금 항목의 음식 이름에 들어 있는 글자. 앞뒤 공백을 지우고 영문 대소문자를 구분하지 않는다. 비면 없음
 * @param modelVersion 예측한 모델 버전. 같아야 한다
 * @param minConfidence 첫 번째 후보의 신뢰도 하한(포함)
 * @param maxConfidence 첫 번째 후보의 신뢰도 상한(포함)
 * @throws BusinessException 기간이나 신뢰도 범위가 뒤집혔거나 범위를 벗어나면, 음식 이름이 너무 길면 {@code INVALID_INPUT}
 */
public record CorrectionPairFilter(
        LocalDate from,
        LocalDate to,
        Boolean corrected,
        String foodName,
        String modelVersion,
        BigDecimal minConfidence,
        BigDecimal maxConfidence) {

    static final int FOOD_NAME_MAX_LENGTH = 100;

    public CorrectionPairFilter {
        requireQueryable("from", from);
        requireQueryable("to", to);
        if (from != null && to != null && from.isAfter(to)) {
            throw invalid("from: to보다 늦을 수 없다");
        }
        foodName = foodName == null || foodName.isBlank() ? null : foodName.strip();
        if (foodName != null && foodName.length() > FOOD_NAME_MAX_LENGTH) {
            throw invalid("foodName: " + FOOD_NAME_MAX_LENGTH + "자 이하여야 한다");
        }
        modelVersion = modelVersion == null || modelVersion.isBlank() ? null : modelVersion;
        requireConfidence("minConfidence", minConfidence);
        requireConfidence("maxConfidence", maxConfidence);
        if (minConfidence != null
                && maxConfidence != null
                && minConfidence.compareTo(maxConfidence) > 0) {
            throw invalid("minConfidence: maxConfidence보다 클 수 없다");
        }
    }

    /** 조건이 하나도 없는 필터. */
    public static CorrectionPairFilter none() {
        return new CorrectionPairFilter(null, null, null, null, null, null, null);
    }

    boolean matches(CorrectionPairView pair) {
        if (corrected != null && corrected != pair.corrected()) {
            return false;
        }
        BigDecimal top = pair.candidates().getFirst().confidence();
        if (minConfidence != null && top.compareTo(minConfidence) < 0) {
            return false;
        }
        if (maxConfidence != null && top.compareTo(maxConfidence) > 0) {
            return false;
        }
        return foodName == null || containsFoodName(pair);
    }

    private boolean containsFoodName(CorrectionPairView pair) {
        String needle = foodName.toLowerCase(Locale.ROOT);
        return pair.candidates().stream()
                        .anyMatch(c -> c.foodName().toLowerCase(Locale.ROOT).contains(needle))
                || pair.items().stream()
                        .anyMatch(i -> i.foodName().toLowerCase(Locale.ROOT).contains(needle));
    }

    private static void requireQueryable(String field, LocalDate date) {
        if (date != null
                && (date.isBefore(MealQueryService.QUERYABLE_FROM)
                        || date.isAfter(MealQueryService.QUERYABLE_TO))) {
            throw invalid(field + ": 1000-01-01부터 9999-12-30까지 조회할 수 있다");
        }
    }

    private static void requireConfidence(String field, BigDecimal confidence) {
        if (confidence != null
                && (confidence.signum() < 0 || confidence.compareTo(BigDecimal.ONE) > 0)) {
            throw invalid(field + ": 0 이상 1 이하여야 한다");
        }
    }

    private static BusinessException invalid(String message) {
        return new BusinessException(ErrorCode.INVALID_INPUT, message);
    }
}

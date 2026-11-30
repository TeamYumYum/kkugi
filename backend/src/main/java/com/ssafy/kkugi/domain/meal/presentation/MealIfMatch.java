package com.ssafy.kkugi.domain.meal.presentation;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 수정·삭제의 {@code If-Match} 헤더. 클라이언트가 마지막으로 본 식사 {@code version}이다. 본문이 없는 DELETE와 PATCH를 같은 방식으로
 * 다루려고 헤더를 쓴다(docs/design/models/meal.md 7장).
 */
final class MealIfMatch {

    private static final Pattern VALUE =
            Pattern.compile("^(?:W/)?\"?([0-9]+)\"?$", Pattern.CASE_INSENSITIVE);

    private MealIfMatch() {}

    static long parse(String raw) {
        if (raw == null || raw.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "If-Match 헤더에 식사 버전이 필요하다");
        }
        Matcher matcher = VALUE.matcher(raw.trim());
        if (!matcher.matches()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "If-Match 헤더는 식사 버전(정수)이어야 한다");
        }
        try {
            return Long.parseLong(matcher.group(1));
        } catch (NumberFormatException e) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "If-Match 헤더는 식사 버전(정수)이어야 한다");
        }
    }
}

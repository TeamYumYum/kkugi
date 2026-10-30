package com.ssafy.kkugi.domain.meal.model;

import java.time.YearMonth;
import java.time.ZoneId;
import java.util.Locale;
import java.util.UUID;

/**
 * 식사 사진의 S3 객체 키 {@code meal-photos/{yyyy}/{MM}/{UUID}.{확장자}}(S15P31E101-387). 회원 ID를 넣지 않아 키만으로
 * 누구의 사진인지 알 수 없고, 연·월 경로로 수명주기 규칙을 걸 수 있다.
 */
public final class MealPhotoObjectKey {

    public static final String PREFIX = "meal-photos/";

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private MealPhotoObjectKey() {}

    /** 한국 시간 이번 달 경로에 새 키를 만든다. */
    public static String generate(PhotoFormat format) {
        return generate(format, YearMonth.now(SEOUL), UUID.randomUUID());
    }

    /** 그 달 경로에 새 키를 만든다. 옛 사진을 옮길 때 처음 저장된 달을 쓴다(S15P31E101-390). */
    public static String generate(PhotoFormat format, YearMonth month) {
        return generate(format, month, UUID.randomUUID());
    }

    static String generate(PhotoFormat format, YearMonth month, UUID id) {
        return "%s%04d/%02d/%s.%s"
                .formatted(
                        PREFIX,
                        month.getYear(),
                        month.getMonthValue(),
                        id,
                        format.name().toLowerCase(Locale.ROOT));
    }
}

package com.ssafy.kkugi.global.event;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** 발행 기록 장치를 검사하는 테스트용 이벤트다. 직렬화를 확인하도록 {@code java.time}, enum, 중첩 record를 담는다(플랜 T6). */
record TestDurableEvent(
        String key, LocalDateTime occurredAt, LocalDate day, Kind kind, Detail detail) {

    enum Kind {
        MEAL,
        WORKOUT
    }

    record Detail(long amount, String note) {}

    static TestDurableEvent of(String key) {
        return new TestDurableEvent(
                key,
                LocalDateTime.of(2026, 11, 19, 12, 30, 15, 123_456_000),
                LocalDate.of(2026, 11, 19),
                Kind.MEAL,
                new Detail(42L, "중첩"));
    }
}

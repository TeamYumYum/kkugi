package com.ssafy.kkugi.infrastructure.fcm;

import java.util.Map;
import java.util.Set;

/**
 * 회원 폰으로 보낼 알림 한 건(모델 문서 2.2 발송 규칙, S15P31E101-362 플랜 D6). 데이터 메시지로만 보내고, 폰이 대상 회원을 다시 확인한 뒤 알림 키를
 * tag로 써서 같은 키의 알림을 덮어쓴다.
 *
 * @param key 알림 키. 같은 키의 알림은 폰에서 하나로 보인다. 예: {@code MEAL_REMINDER:2026-10-30}
 * @param title 알림 제목
 * @param body 알림 본문
 * @param extra 폰이 화면을 열 때 쓸 추가 데이터. {@link #RESERVED_FIELDS}를 쓸 수 없다
 */
public record PushMessage(String key, String title, String body, Map<String, String> extra) {

    public static final String FIELD_MEMBER_ID = "memberId";
    public static final String FIELD_KEY = "key";
    public static final String FIELD_TITLE = "title";
    public static final String FIELD_BODY = "body";

    /** 폰과 맞춘 데이터 필드 이름(S15P31E101-363 플랜 U5). 추가 데이터가 덮어쓸 수 없다. */
    public static final Set<String> RESERVED_FIELDS =
            Set.of(FIELD_MEMBER_ID, FIELD_KEY, FIELD_TITLE, FIELD_BODY);

    /** FCM이 데이터 키로 받지 않는 이름. 쓰면 그 알림이 모든 토큰에서 {@code INVALID_ARGUMENT}로 실패한다(리뷰 V4). */
    static final Set<String> FCM_RESERVED_KEYS = Set.of("from", "message_type");

    static final Set<String> FCM_RESERVED_PREFIXES = Set.of("google.", "gcm.");

    public PushMessage {
        requireText(key, "알림 키");
        requireText(title, "알림 제목");
        requireText(body, "알림 본문");
        extra = extra == null ? Map.of() : Map.copyOf(extra);
        for (String field : extra.keySet()) {
            if (RESERVED_FIELDS.contains(field) || isFcmReserved(field)) {
                throw new IllegalArgumentException("추가 데이터가 예약된 필드를 쓴다: " + field);
            }
        }
    }

    private static boolean isFcmReserved(String field) {
        return FCM_RESERVED_KEYS.contains(field)
                || FCM_RESERVED_PREFIXES.stream().anyMatch(field::startsWith);
    }

    public static PushMessage of(String key, String title, String body) {
        return new PushMessage(key, title, body, Map.of());
    }

    private static void requireText(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + "이(가) 비어 있다");
        }
    }
}

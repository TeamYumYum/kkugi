package com.ssafy.kkugi.infrastructure.fcm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

// S15P31E101-362 리뷰 V3·V4. 알림 한 건의 규칙: 키·제목·본문은 비울 수 없고, 추가 데이터는 폰과 맞춘 필드와 FCM 예약 키를 쓸 수 없다.
class PushMessageTest {

    @Test
    void 추가_데이터를_복사해_둔다() {
        PushMessage message = new PushMessage("K", "제목", "본문", Map.of("screen", "meal"));

        assertThat(message.extra()).containsExactly(Map.entry("screen", "meal"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", " "})
    void 키_제목_본문이_비면_거절한다(String blank) {
        assertThatThrownBy(() -> PushMessage.of(blank, "제목", "본문"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PushMessage.of("K", blank, "본문"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> PushMessage.of("K", "제목", blank))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"memberId", "key", "title", "body"})
    void 폰과_맞춘_필드를_덮어쓸_수_없다(String field) {
        assertThatThrownBy(() -> new PushMessage("K", "제목", "본문", Map.of(field, "x")))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"from", "message_type", "google.c.a.e", "gcm.notification.title"})
    void FCM_예약_키를_쓸_수_없다(String field) {
        assertThatThrownBy(() -> new PushMessage("K", "제목", "본문", Map.of(field, "x")))
                .isInstanceOf(IllegalArgumentException.class);
    }
}

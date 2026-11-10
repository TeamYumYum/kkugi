package com.ssafy.kkugi.infrastructure.fcm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

// S15P31E101-616 플랜 T1. 뱃지 알림의 키·제목·본문·추가 데이터
class FcmBadgeNotifierTest {

    @Test
    void 뱃지_알림_메시지() {
        FcmNotifier transport = mock(FcmNotifier.class);

        new FcmBadgeNotifier(transport).notifyAwarded(7L, 12L, "식단 7일 연속");

        ArgumentCaptor<PushMessage> sent = ArgumentCaptor.forClass(PushMessage.class);
        verify(transport).send(eq(7L), sent.capture());
        PushMessage message = sent.getValue();
        assertThat(message.key()).isEqualTo("BADGE:12");
        assertThat(message.title()).isEqualTo("새 뱃지를 받았어요");
        assertThat(message.body()).isEqualTo("식단 7일 연속");
        assertThat(message.extra()).isEqualTo(Map.of("badgeId", "12"));
    }
}

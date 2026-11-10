package com.ssafy.kkugi.infrastructure.fcm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import java.time.LocalDate;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class FcmLastMealNotifierTest {
    @Test
    void sendsFoodNameWithoutGrams() {
        FcmNotifier transport = mock(FcmNotifier.class);
        new FcmLastMealNotifier(transport)
                .notifyRecommendation(1L, LocalDate.of(2026, 11, 3), "비빔밥");
        ArgumentCaptor<PushMessage> sent = ArgumentCaptor.forClass(PushMessage.class);
        verify(transport).send(eq(1L), sent.capture());
        PushMessage message = sent.getValue();
        assertThat(message.key()).isEqualTo("LAST_MEAL:2026-11-03");
        assertThat(message.title()).isEqualTo("오늘의 마지막 끼니");
        assertThat(message.body()).isEqualTo("비빔밥 어때요?").doesNotContain("g", "그램");
        assertThat(message.extra()).isEqualTo(Map.of("type", "LAST_MEAL", "date", "2026-11-03"));
    }

    @Test
    void sendsComboNameOrLightDinnerNotice() {
        FcmNotifier transport = mock(FcmNotifier.class);
        var notifier = new FcmLastMealNotifier(transport);
        var date = LocalDate.of(2026, 11, 9);
        notifier.notifyRecommendation(1L, date, "쌀밥, 생선구이", false);
        notifier.notifyRecommendation(1L, date, "달걀, 샐러드", true);
        var sent = ArgumentCaptor.forClass(PushMessage.class);
        verify(transport, times(2)).send(eq(1L), sent.capture());
        assertThat(sent.getAllValues().get(0).body()).isEqualTo("쌀밥, 생선구이 어때요?");
        assertThat(sent.getAllValues().get(1).body()).isEqualTo("칼로리가 얼마 남지 않아 가벼운 음식을 추천해요");
    }
}

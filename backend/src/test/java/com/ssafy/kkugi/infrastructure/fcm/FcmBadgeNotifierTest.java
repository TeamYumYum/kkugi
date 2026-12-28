package com.ssafy.kkugi.infrastructure.fcm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.ssafy.kkugi.domain.growth.event.CumulativeBadgeAwarded;
import com.ssafy.kkugi.domain.growth.event.FirstRecordBadgeAwarded;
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

    @Test
    void 첫_기록과_누적_뱃지_이벤트는_푸시를_보낸다() {
        FcmNotifier transport = mock(FcmNotifier.class);
        FcmBadgeNotifier notifier = new FcmBadgeNotifier(transport);

        notifier.pushFirstRecord(new FirstRecordBadgeAwarded(7L, 12L, "첫 식사 기록", false));
        notifier.pushCumulative(new CumulativeBadgeAwarded(8L, 13L, "단백질 500g", false));

        verify(transport).enqueuePush(7L, FcmBadgeNotifier.messageOf(12L, "첫 식사 기록"));
        verify(transport).enqueuePush(8L, FcmBadgeNotifier.messageOf(13L, "단백질 500g"));
    }

    @Test
    void 합성_회원에게는_뱃지_푸시를_보내지_않는다() {
        FcmNotifier transport = mock(FcmNotifier.class);
        FcmBadgeNotifier notifier = new FcmBadgeNotifier(transport);

        notifier.pushFirstRecord(new FirstRecordBadgeAwarded(7L, 12L, "첫 식사 기록", true));
        notifier.pushCumulative(new CumulativeBadgeAwarded(7L, 13L, "단백질 500g", true));

        verifyNoInteractions(transport);
    }
}

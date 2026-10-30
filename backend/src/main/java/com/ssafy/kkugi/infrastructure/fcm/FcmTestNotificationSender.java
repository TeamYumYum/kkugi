package com.ssafy.kkugi.infrastructure.fcm;

import com.ssafy.kkugi.domain.member.application.TestNotificationSender;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 시험 알림을 {@link FcmNotifier}로 보낸다(S15P31E101-362 플랜 U4 A). */
@Component
@RequiredArgsConstructor
class FcmTestNotificationSender implements TestNotificationSender {

    static final PushMessage MESSAGE =
            PushMessage.of("TEST", "꾸기 시험 알림", "알림이 잘 오는지 확인하는 시험 알림이에요.");

    private final FcmNotifier notifier;

    @Override
    public void sendTo(Long memberId) {
        notifier.send(memberId, MESSAGE);
    }
}

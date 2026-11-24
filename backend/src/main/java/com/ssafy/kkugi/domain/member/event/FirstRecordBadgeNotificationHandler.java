package com.ssafy.kkugi.domain.member.event;

import com.ssafy.kkugi.domain.growth.event.FirstRecordBadgeAwarded;
import com.ssafy.kkugi.domain.member.application.MemberNotifications;
import com.ssafy.kkugi.global.event.DurableEventHandler;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Component
@RequiredArgsConstructor
public class FirstRecordBadgeNotificationHandler {

    private final MemberNotifications notifications;

    @DurableEventHandler(id = "member.first-record-badge-notification")
    public void on(FirstRecordBadgeAwarded event) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            // 실행기가 꽉 차면 지급한 이벤트 스레드가 직접 호출할 수 있다. 릴레이에 다시 맡긴다.
            throw new IllegalTransactionStateException("배지 지급 트랜잭션에서 알림함 저장을 미룬다.");
        }
        notifications.recordOnce(
                event.memberId(),
                FirstRecordBadgeAwarded.notificationKey(event.badgeId()),
                FirstRecordBadgeAwarded.NOTIFICATION_TITLE,
                event.badgeName(),
                FirstRecordBadgeAwarded.notificationData(event.badgeId()));
    }
}

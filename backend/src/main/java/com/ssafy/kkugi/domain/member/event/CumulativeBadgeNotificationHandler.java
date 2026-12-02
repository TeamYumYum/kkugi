package com.ssafy.kkugi.domain.member.event;

import com.ssafy.kkugi.domain.growth.event.CumulativeBadgeAwarded;
import com.ssafy.kkugi.domain.growth.event.FirstRecordBadgeAwarded;
import com.ssafy.kkugi.domain.member.application.MemberNotifications;
import com.ssafy.kkugi.global.event.DurableEventHandler;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 누적 뱃지 지급을 알림함에 한 번 남긴다(S15P31E101-804). 첫 기록 뱃지 알림({@link FirstRecordBadgeNotificationHandler})과
 * 같은 방식이다. 같은 이벤트가 다시 와도 {@link MemberNotifications#recordOnce}가 이미 있는 알림을 그대로 둔다.
 *
 * <p><b>{@code id}는 배포 뒤 바꾸지 않는다</b>(ADR-0035).
 */
@Component
@RequiredArgsConstructor
public class CumulativeBadgeNotificationHandler {

    private final MemberNotifications notifications;

    @DurableEventHandler(id = "member.cumulative-badge-notification")
    public void on(CumulativeBadgeAwarded event) {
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

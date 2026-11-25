package com.ssafy.kkugi.infrastructure.fcm;

import com.ssafy.kkugi.domain.growth.application.BadgeNotifier;
import com.ssafy.kkugi.domain.growth.event.CumulativeBadgeAwarded;
import com.ssafy.kkugi.domain.growth.event.FirstRecordBadgeAwarded;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 새 뱃지 알림을 {@link FcmNotifier}로 보낸다(S15P31E101-616, ADR-0021·0022). 알림 키는 {@code BADGE:<뱃지 ID>}이고,
 * 뱃지는 회원당 한 번만 지급되므로 같은 키가 다시 오지 않는다. 본문은 뱃지 이름이다(시안 G H4). 폰은 알림함에서 이 알림을 누르면 성장 탭을 연다.
 */
@Component
@RequiredArgsConstructor
class FcmBadgeNotifier implements BadgeNotifier {

    private final FcmNotifier notifier;

    @Override
    public void notifyAwarded(Long memberId, Long badgeId, String badgeName) {
        notifier.send(memberId, messageOf(badgeId, badgeName));
    }

    @TransactionalEventListener
    public void pushFirstRecord(FirstRecordBadgeAwarded event) {
        if (!event.syntheticMember()) {
            notifier.enqueuePush(event.memberId(), messageOf(event.badgeId(), event.badgeName()));
        }
    }

    /** 누적 뱃지 푸시. 알림함 기록은 발행 기록 핸들러가 남기므로 여기서는 보내기만 한다(S15P31E101-804). */
    @TransactionalEventListener
    public void pushCumulative(CumulativeBadgeAwarded event) {
        if (!event.syntheticMember()) {
            notifier.enqueuePush(event.memberId(), messageOf(event.badgeId(), event.badgeName()));
        }
    }

    static PushMessage messageOf(Long badgeId, String badgeName) {
        return new PushMessage(
                FirstRecordBadgeAwarded.notificationKey(badgeId),
                FirstRecordBadgeAwarded.NOTIFICATION_TITLE,
                badgeName,
                FirstRecordBadgeAwarded.notificationData(badgeId));
    }
}

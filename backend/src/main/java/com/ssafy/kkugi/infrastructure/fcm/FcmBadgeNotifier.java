package com.ssafy.kkugi.infrastructure.fcm;

import com.ssafy.kkugi.domain.growth.application.BadgeNotifier;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 새 뱃지 알림을 {@link FcmNotifier}로 보낸다(S15P31E101-616, ADR-0021·0022). 알림 키는 {@code BADGE:<뱃지 ID>}이고,
 * 뱃지는 회원당 한 번만 지급되므로 같은 키가 다시 오지 않는다. 본문은 뱃지 이름이다(시안 G H4). 폰은 알림함에서 이 알림을 누르면 성장 탭을 연다.
 */
@Component
@RequiredArgsConstructor
class FcmBadgeNotifier implements BadgeNotifier {

    static final String KEY_PREFIX = "BADGE:";
    static final String FIELD_BADGE_ID = "badgeId";
    static final String TITLE = "새 뱃지를 받았어요";

    private final FcmNotifier notifier;

    @Override
    public void notifyAwarded(Long memberId, Long badgeId, String badgeName) {
        notifier.send(memberId, messageOf(badgeId, badgeName));
    }

    static PushMessage messageOf(Long badgeId, String badgeName) {
        return new PushMessage(
                KEY_PREFIX + badgeId, TITLE, badgeName, Map.of(FIELD_BADGE_ID, badgeId.toString()));
    }
}

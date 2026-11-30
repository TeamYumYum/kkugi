package com.ssafy.kkugi.domain.growth.event;

import java.util.Map;

/** 첫 기록 뱃지 지급 사실과 기존 배지 알림에 쓰는 값. */
public record FirstRecordBadgeAwarded(
        Long memberId, Long badgeId, String badgeName, boolean syntheticMember) {

    public static final String NOTIFICATION_TITLE = "새 뱃지를 받았어요";

    public static String notificationKey(Long badgeId) {
        return "BADGE:" + badgeId;
    }

    public static Map<String, String> notificationData(Long badgeId) {
        return Map.of("badgeId", badgeId.toString());
    }
}

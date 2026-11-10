package com.ssafy.kkugi.domain.growth.application;

import com.ssafy.kkugi.domain.growth.model.Badge;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

/** 저장된 정의와 본인의 획득 사실만 합친 읽기 값. earnedAt이 null이면 미획득이다. */
public record GrowthBadge(
        String code,
        String name,
        String description,
        String category,
        String conditionKind,
        int threshold,
        OffsetDateTime earnedAt) {

    /** 방금 지급한 뱃지의 읽기 값. 성장 요약과 같은 칸을 담아 화면이 두 곳에서 같은 모양을 받는다. */
    public static GrowthBadge awarded(Badge badge, LocalDateTime earnedAt) {
        return new GrowthBadge(
                badge.getCode(),
                badge.getName(),
                badge.getDescription(),
                badge.getCategory(),
                badge.getConditionKind(),
                badge.getThreshold(),
                earnedAt.atOffset(ZoneOffset.ofHours(9)));
    }
}

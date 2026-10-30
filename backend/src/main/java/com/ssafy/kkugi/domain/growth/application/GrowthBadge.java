package com.ssafy.kkugi.domain.growth.application;

import java.time.OffsetDateTime;

/** 저장된 정의와 본인의 획득 사실만 합친 읽기 값. earnedAt이 null이면 미획득이다. */
public record GrowthBadge(
        String code,
        String name,
        String description,
        String category,
        String conditionKind,
        int threshold,
        OffsetDateTime earnedAt) {}

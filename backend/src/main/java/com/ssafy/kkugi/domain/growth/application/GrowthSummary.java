package com.ssafy.kkugi.domain.growth.application;

import com.ssafy.kkugi.domain.growth.model.Streak;
import com.ssafy.kkugi.domain.growth.model.StreakEntry;
import java.time.LocalDate;
import java.util.List;

/**
 * 회원 한 명의 성장 결과(REQ-GROWTH-11, 모델 문서 6장). 성장 기록이 없으면 {@code started}가 거짓이고 두 스트릭은 0이다.
 *
 * @param startedOn 성장 시작일. 성장 기록이 없으면 null
 * @param dietThisWeek 이번 주 월요일부터 오늘까지 판정이 끝난 날의 결과. 날짜순이다
 */
public record GrowthSummary(
        boolean started,
        LocalDate startedOn,
        Streak diet,
        List<StreakEntry> dietThisWeek,
        Streak workout,
        LocalDate today,
        List<GrowthBadge> badges,
        GrowthPath path) {

    public GrowthSummary {
        dietThisWeek = List.copyOf(dietThisWeek);
        badges = List.copyOf(badges);
    }
}

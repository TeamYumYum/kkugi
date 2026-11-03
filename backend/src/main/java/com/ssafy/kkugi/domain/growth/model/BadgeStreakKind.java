package com.ssafy.kkugi.domain.growth.model;

import java.util.List;
import lombok.Getter;

/**
 * 스트릭 마일스톤 뱃지의 묶음과 조건 종류(모델 문서 8.3절 B7, REQ-GROWTH-08). 식단은 일 수를 세고 운동은 주 수를 센다.
 *
 * <p>운동이 {@code STREAK_DAYS}를 함께 쓰면 정의 조회가 두 묶음을 가르지 못한다. 그래서 조건 종류도 묶음마다 따로 둔다(플랜 S15P31E101-451
 * 설계 결정 2).
 *
 * <p>{@code thresholds}는 시드가 넣어야 할 문턱의 전부이자 순서다. 지급 직전에 저장된 정의와 대조해 시드 누락을 드러낸다(같은 플랜 설계 결정 7).
 */
@Getter
public enum BadgeStreakKind {
    DIET("DIET", "STREAK_DAYS", List.of(3, 7, 30, 100)),
    WORKOUT("WORKOUT", "STREAK_WEEKS", List.of(1, 4, 12, 26));

    private final String category;
    private final String conditionKind;
    private final List<Integer> thresholds;

    BadgeStreakKind(String category, String conditionKind, List<Integer> thresholds) {
        this.category = category;
        this.conditionKind = conditionKind;
        this.thresholds = thresholds;
    }

    /** 가장 낮은 문턱. 최장 스트릭이 이보다 짧으면 받을 수 있는 단계가 하나도 없다. */
    public int lowestThreshold() {
        return thresholds.getFirst();
    }
}

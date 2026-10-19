package com.ssafy.kkugi.domain.growth.model;

import jakarta.persistence.Embeddable;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 스트릭(모델 문서 1.2, 규칙 2~8). 현재 수, 최장 수, 가장 늦은 판정 단위를 함께 든다. 결과가 도착한 순서가 아니라 판정 이력 전체를 날짜순으로 보고 세므로,
 * 같은 이력이면 언제 세어도 같은 값이 나온다(규칙 6). 만든 뒤 바뀌지 않고 다시 셀 때마다 새 값을 만든다. 컬럼 이름은 담는 쪽이 정한다.
 */
@Embeddable
@Getter
@EqualsAndHashCode
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Streak {

    /** 가장 늦은 판정 단위부터 거슬러 올라가며 빈칸 없이 이어진 달성 수. 가장 늦은 단위가 미달성이면 0이다. */
    private int current;

    /** 이어진 달성 구간 가운데 가장 긴 구간의 길이. 판정 기록은 늘어나기만 하므로 줄지 않는다(규칙 4). */
    private int longest;

    /** 가장 늦은 판정 날짜(주 단위면 주 시작일). 판정이 하나도 없으면 null이다. */
    private LocalDate lastJudgedOn;

    private Streak(int current, int longest, LocalDate lastJudgedOn) {
        this.current = current;
        this.longest = longest;
        this.lastJudgedOn = lastJudgedOn;
    }

    /** 판정 이력이 없는 스트릭. 0에서 시작한다(규칙 1). */
    public static Streak empty() {
        return new Streak(0, 0, null);
    }

    /**
     * 판정 이력 전체로 센다. 달성이면 바로 앞 단위도 달성으로 기록되어 있을 때만 이어 가고, 앞 단위의 기록이 없거나 미달성이면 1부터 다시 센다(규칙 2). 미달성은
     * 유예 없이 0으로 끊는다(규칙 3). 같은 단위가 둘 있으면 판정 기록의 유일 제약이 깨진 것이므로 거부한다.
     */
    public static Streak count(StreakUnit unit, List<StreakEntry> history) {
        List<StreakEntry> sorted =
                history.stream().sorted(Comparator.comparing(StreakEntry::on)).toList();
        int run = 0;
        int longest = 0;
        StreakEntry previous = null;
        for (StreakEntry entry : sorted) {
            if (previous != null && previous.on().equals(entry.on())) {
                throw new IllegalArgumentException("같은 단위의 판정이 둘이다: " + entry.on());
            }
            if (!entry.achieved()) {
                run = 0;
            } else if (previous != null
                    && previous.achieved()
                    && previous.on().equals(unit.previous(entry.on()))) {
                run++;
            } else {
                run = 1;
            }
            longest = Math.max(longest, run);
            previous = entry;
        }
        return new Streak(run, longest, previous == null ? null : previous.on());
    }
}

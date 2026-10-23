package com.ssafy.kkugi.domain.growth.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

// 플랜 T3~T6·T9~T11·T21·T22. 스트릭 셈법은 값 객체가 지킨다(ADR-0016, 모델 문서 규칙 2~4·8). 날짜는 2026년 한국 시간 기준이다.
class StreakTest {

    private static LocalDate d(int month, int day) {
        return LocalDate.of(2026, month, day);
    }

    private static StreakEntry hit(int month, int day) {
        return new StreakEntry(d(month, day), true);
    }

    private static StreakEntry miss(int month, int day) {
        return new StreakEntry(d(month, day), false);
    }

    private static List<StreakEntry> with(List<StreakEntry> history, StreakEntry added) {
        List<StreakEntry> result = new ArrayList<>(history);
        result.add(added);
        return result;
    }

    @Test
    void 전날도_달성이면_식단_스트릭이_1일_늘어난다() {
        List<StreakEntry> history = List.of(hit(10, 16), hit(10, 17), hit(10, 18));
        assertThat(Streak.count(StreakUnit.DAY, history).getCurrent()).isEqualTo(3);

        Streak streak = Streak.count(StreakUnit.DAY, with(history, hit(10, 19)));

        assertThat(streak.getCurrent()).isEqualTo(4);
        assertThat(streak.getLongest()).isEqualTo(4);
        assertThat(streak.getLastJudgedOn()).isEqualTo(d(10, 19));
    }

    @Test
    void 전날이_미달성이면_식단_스트릭은_1일부터_센다() {
        List<StreakEntry> history = List.of(miss(10, 18));
        assertThat(Streak.count(StreakUnit.DAY, history).getCurrent()).isZero();

        assertThat(Streak.count(StreakUnit.DAY, with(history, hit(10, 19))).getCurrent())
                .isEqualTo(1);
    }

    @Test
    void 판정_기록이_하나도_없으면_첫_달성은_1일이다() {
        assertThat(Streak.count(StreakUnit.DAY, List.of())).isEqualTo(Streak.empty());

        assertThat(Streak.count(StreakUnit.DAY, List.of(hit(10, 19))).getCurrent()).isEqualTo(1);
    }

    @Test
    void 미달성이면_식단_스트릭은_0일이고_다음_달성은_1일부터다() {
        List<StreakEntry> history = List.of(hit(10, 16), hit(10, 17), hit(10, 18), hit(10, 19));

        List<StreakEntry> missed = with(history, miss(10, 20));
        Streak afterMiss = Streak.count(StreakUnit.DAY, missed);
        Streak afterNextHit = Streak.count(StreakUnit.DAY, with(missed, hit(10, 21)));

        assertThat(afterMiss.getCurrent()).isZero();
        assertThat(afterMiss.getLongest()).isEqualTo(4);
        assertThat(afterNextHit.getCurrent()).isEqualTo(1);
        assertThat(afterNextHit.getLongest()).isEqualTo(4);
    }

    @Test
    void 직전_날짜_기록이_없으면_식단_스트릭은_1일부터_센다() {
        List<StreakEntry> history = List.of(hit(10, 15), hit(10, 16), hit(10, 17));

        Streak streak = Streak.count(StreakUnit.DAY, with(history, hit(10, 19)));

        assertThat(streak.getCurrent()).isEqualTo(1);
        assertThat(streak.getLongest()).isEqualTo(3);
        assertThat(streak.getLastJudgedOn()).isEqualTo(d(10, 19));
    }

    @Test
    void 직전_주도_달성이면_운동_스트릭이_1주_늘어난다() {
        List<StreakEntry> history = List.of(hit(9, 28), hit(10, 5));
        assertThat(Streak.count(StreakUnit.WEEK, history).getCurrent()).isEqualTo(2);

        Streak streak = Streak.count(StreakUnit.WEEK, with(history, hit(10, 12)));

        assertThat(streak.getCurrent()).isEqualTo(3);
        assertThat(streak.getLongest()).isEqualTo(3);
        assertThat(streak.getLastJudgedOn()).isEqualTo(d(10, 12));
    }

    @Test
    void 직전_주가_미달성이면_운동_스트릭은_1주부터_센다() {
        Streak streak = Streak.count(StreakUnit.WEEK, List.of(miss(10, 5), hit(10, 12)));

        assertThat(streak.getCurrent()).isEqualTo(1);
    }

    @Test
    void 주간_미달성이면_운동_스트릭은_0주이고_최장은_남는다() {
        List<StreakEntry> history = List.of(hit(9, 28), hit(10, 5), hit(10, 12));

        Streak streak = Streak.count(StreakUnit.WEEK, with(history, miss(10, 19)));

        assertThat(streak.getCurrent()).isZero();
        assertThat(streak.getLongest()).isEqualTo(3);
    }

    @Test
    void 직전_주_기록이_없으면_운동_스트릭은_1주부터_센다() {
        List<StreakEntry> history = List.of(hit(9, 28), hit(10, 5));

        Streak streak = Streak.count(StreakUnit.WEEK, with(history, hit(10, 19)));

        assertThat(streak.getCurrent()).isEqualTo(1);
        assertThat(streak.getLongest()).isEqualTo(2);
        assertThat(streak.getLastJudgedOn()).isEqualTo(d(10, 19));
    }

    @Test
    void 같은_단위의_판정이_둘이면_거부한다() {
        // S15P31E101-225 플랜 6장 2026-10-23 제안, 2.2절 14번.
        // 복구를 행 갱신이 아니라 행 추가로 설계하면 같은 주가 두 번 들어와 여기서 터진다. 그 가드를 고정한다
        assertThatThrownBy(() -> Streak.count(StreakUnit.WEEK, List.of(hit(10, 5), hit(10, 5))))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> Streak.count(StreakUnit.DAY, List.of(hit(10, 5), miss(10, 5))))
                .isInstanceOf(IllegalArgumentException.class);
    }
}

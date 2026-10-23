package com.ssafy.kkugi.domain.growth.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;

// 플랜 S15P31E101-225 T1·T2. 주간 판정 기록의 복구 규칙과 입력 계약은 엔티티가 지킨다(ADR-0021).
// 날짜는 2026년 한국 시간 기준이고 10/12·10/19는 월요일이다.
class WeeklyJudgmentTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 10, 12);

    @Test
    void 일반_판정은_INITIAL이고_복구는_RECOVERY다() {
        WeeklyJudgment initial = WeeklyJudgment.record(1L, MONDAY, false);

        assertThat(initial.getResultKind()).isEqualTo(WeeklyResultKind.INITIAL);
        assertThat(initial.isAchieved()).isFalse();

        assertThat(initial.recover()).isTrue();

        assertThat(initial.getMemberId()).isEqualTo(1L);
        assertThat(initial.getWeekStartDate()).isEqualTo(MONDAY);
        assertThat(initial.isAchieved()).isTrue();
        assertThat(initial.getResultKind()).isEqualTo(WeeklyResultKind.RECOVERY);
    }

    @Test
    void 그_주의_결과가_없을_때의_복구는_달성으로_보관한다() {
        WeeklyJudgment recovered = WeeklyJudgment.recovered(2L, MONDAY);

        assertThat(recovered.getMemberId()).isEqualTo(2L);
        assertThat(recovered.getWeekStartDate()).isEqualTo(MONDAY);
        assertThat(recovered.isAchieved()).isTrue();
        assertThat(recovered.getResultKind()).isEqualTo(WeeklyResultKind.RECOVERY);
    }

    @Test
    void 이미_달성인_주의_복구는_아무것도_바꾸지_않는다() {
        WeeklyJudgment achieved = WeeklyJudgment.record(1L, MONDAY, true);

        assertThat(achieved.recover()).isFalse();

        // 일반 달성은 복구로 덮어 RECOVERY가 되지 않는다. 같은 복구를 거듭 보내도 결과가 같다(W15, T7)
        assertThat(achieved.isAchieved()).isTrue();
        assertThat(achieved.getResultKind()).isEqualTo(WeeklyResultKind.INITIAL);

        WeeklyJudgment twice = WeeklyJudgment.record(1L, MONDAY, false);
        twice.recover();
        assertThat(twice.recover()).isFalse();
        assertThat(twice.getResultKind()).isEqualTo(WeeklyResultKind.RECOVERY);
    }

    @Test
    void 달성을_취소하는_길은_없다() {
        // 2.2절 15번. 복구는 미달성에서 달성 방향으로만 간다. 이 제한이 최고 기록 보존의 근거다(Q-GROWTH-05, W11)
        assertThat(WeeklyJudgment.class.getDeclaredMethods())
                .extracting(java.lang.reflect.Method::getName)
                .doesNotContain("cancel", "revoke", "unachieve", "setAchieved");
    }

    @Test
    void 회원_식별자가_양수가_아니면_거부한다() {
        assertThatThrownBy(() -> WeeklyJudgment.record(null, MONDAY, true))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WeeklyJudgment.record(0L, MONDAY, true))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WeeklyJudgment.record(-1L, MONDAY, true))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WeeklyJudgment.recovered(null, MONDAY))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WeeklyJudgment.recovered(0L, MONDAY))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 주_시작일이_월요일이_아니면_거부한다() {
        // 설계 3. 받은 날짜를 다른 주로 바꾸지 않는 대신 계약 위반을 저장 전에 거부한다(규칙 9, Q-GROWTH-09)
        LocalDate tuesday = LocalDate.of(2026, 10, 13);
        LocalDate sunday = LocalDate.of(2026, 10, 18);

        assertThatThrownBy(() -> WeeklyJudgment.record(1L, null, true))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WeeklyJudgment.record(1L, tuesday, true))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WeeklyJudgment.record(1L, sunday, true))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WeeklyJudgment.recovered(1L, null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WeeklyJudgment.recovered(1L, tuesday))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void 복구해도_스트릭_항목의_주는_그대로다() {
        WeeklyJudgment judgment = WeeklyJudgment.record(1L, MONDAY, false);
        assertThat(judgment.toEntry()).isEqualTo(new StreakEntry(MONDAY, false));

        judgment.recover();

        assertThat(judgment.toEntry()).isEqualTo(new StreakEntry(MONDAY, true));
    }
}

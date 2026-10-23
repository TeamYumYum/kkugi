package com.ssafy.kkugi.domain.growth.application;

import static org.assertj.core.api.Assertions.assertThat;

import com.ssafy.kkugi.domain.growth.model.WeeklyJudgment;
import com.ssafy.kkugi.domain.growth.model.WeeklyResultKind;
import java.time.LocalDate;
import java.time.LocalDateTime;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 플랜 S15P31E101-225 T3·T5~T9·T11·T12와 최고 기록 단조성. 주간 운동 결과와 문의 복구가 운동 스트릭에 어떻게 반영되는지를 실제 DB로 확인한다.
 *
 * <p>2026년 10월의 월요일은 9/28, 10/5, 10/12, 10/19, 10/26이다.
 */
class WeeklyGrowthResultTest extends GrowthIntegrationTestSupport {

    @Autowired private GrowthQueryService queryService;

    private int weeks(long memberId) {
        return growth(memberId).getWorkoutStreak().getCurrent();
    }

    private int longestWeeks(long memberId) {
        return growth(memberId).getWorkoutStreak().getLongest();
    }

    private WeeklyJudgment judgment(long memberId, LocalDate week) {
        return weeklyJudgmentRepository
                .findByMemberIdAndWeekStartDate(memberId, week)
                .orElseThrow();
    }

    @Test
    void 달성한_즉시_운동_스트릭이_늘고_진행_중에는_이전_값을_지킨다() {
        // T3, W10. 주가 끝나기를 기다리지 않는다
        service.start(1L, d(9, 28));
        service.applyWeeklyResult(1L, d(9, 28), true);
        service.applyWeeklyResult(1L, d(10, 5), true);

        // 10/12은 아직 결과가 없는 진행 중인 주다
        assertThat(weeks(1L)).isEqualTo(2);

        service.applyWeeklyResult(1L, d(10, 12), true);

        assertThat(weeks(1L)).isEqualTo(3);
        assertThat(longestWeeks(1L)).isEqualTo(3);
        assertThat(growth(1L).getWorkoutStreak().getLastJudgedOn()).isEqualTo(d(10, 12));
    }

    @Test
    void 미달성으로_주가_끝나면_0주가_되고_다음_달성은_1주부터_센다() {
        // T5, W11. 최고 기록은 남는다
        service.start(1L, d(9, 28));
        service.applyWeeklyResult(1L, d(9, 28), true);
        service.applyWeeklyResult(1L, d(10, 5), true);
        assertThat(weeks(1L)).isEqualTo(2);

        service.applyWeeklyResult(1L, d(10, 12), false);

        assertThat(weeks(1L)).isZero();
        assertThat(longestWeeks(1L)).isEqualTo(2);

        service.applyWeeklyResult(1L, d(10, 19), true);

        assertThat(weeks(1L)).isEqualTo(1);
        assertThat(longestWeeks(1L)).isEqualTo(2);
    }

    @Test
    void 가운데_주를_복구하면_그_주부터_이어져_다시_센다() {
        // T6, W15
        service.start(1L, d(9, 28));
        service.applyWeeklyResult(1L, d(9, 28), true);
        service.applyWeeklyResult(1L, d(10, 5), false);
        service.applyWeeklyResult(1L, d(10, 12), true);
        assertThat(weeks(1L)).isEqualTo(1);
        assertThat(longestWeeks(1L)).isEqualTo(1);

        service.recoverWeeklyResult(1L, d(10, 5));

        assertThat(weeks(1L)).isEqualTo(3);
        assertThat(longestWeeks(1L)).isEqualTo(3);
        assertThat(judgment(1L, d(10, 5)).isAchieved()).isTrue();
        assertThat(judgment(1L, d(10, 5)).getResultKind()).isEqualTo(WeeklyResultKind.RECOVERY);
    }

    @Test
    void 같은_복구를_다시_보내도_값과_스트릭이_그대로다() {
        // T7, W15. 행도 늘지 않고 갱신 시각도 움직이지 않는다
        service.start(1L, d(9, 28));
        service.applyWeeklyResult(1L, d(9, 28), true);
        service.applyWeeklyResult(1L, d(10, 5), false);
        service.recoverWeeklyResult(1L, d(10, 5));

        int weeksAfterFirst = weeks(1L);
        int longestAfterFirst = longestWeeks(1L);
        LocalDateTime updatedAfterFirst = judgment(1L, d(10, 5)).getUpdatedAt();

        service.recoverWeeklyResult(1L, d(10, 5));
        service.recoverWeeklyResult(1L, d(10, 5));

        assertThat(weeks(1L)).isEqualTo(weeksAfterFirst);
        assertThat(longestWeeks(1L)).isEqualTo(longestAfterFirst);
        assertThat(judgment(1L, d(10, 5)).getUpdatedAt()).isEqualTo(updatedAfterFirst);
        assertThat(weeklyJudgmentRepository.findAllByMemberIdOrderByWeekStartDateAsc(1L))
                .filteredOn(j -> j.getWeekStartDate().equals(d(10, 5)))
                .hasSize(1);
    }

    @Test
    void 복구한_주는_뒤늦게_온_일반_미달성이_덮지_못한다() {
        // T8, W17
        service.start(1L, d(9, 28));
        service.applyWeeklyResult(1L, d(9, 28), true);
        service.applyWeeklyResult(1L, d(10, 5), false);
        service.recoverWeeklyResult(1L, d(10, 5));
        assertThat(weeks(1L)).isEqualTo(2);

        service.applyWeeklyResult(1L, d(10, 5), false);

        assertThat(judgment(1L, d(10, 5)).isAchieved()).isTrue();
        assertThat(judgment(1L, d(10, 5)).getResultKind()).isEqualTo(WeeklyResultKind.RECOVERY);
        assertThat(weeks(1L)).isEqualTo(2);
    }

    @Test
    void 성장_기록이_없을_때_받은_복구도_보관했다가_시작할_때_센다() {
        // T9, W17. 복구가 일반 결과보다, 또 성장 기록보다 먼저 도착할 수 있다
        service.recoverWeeklyResult(3L, d(10, 5));
        assertThat(growthRecordRepository.findByMemberId(3L)).isEmpty();
        assertThat(judgment(3L, d(10, 5)).getResultKind()).isEqualTo(WeeklyResultKind.RECOVERY);

        service.applyWeeklyResult(3L, d(10, 5), false);
        service.applyWeeklyResult(3L, d(10, 12), true);

        assertThat(judgment(3L, d(10, 5)).isAchieved()).isTrue();

        service.start(3L, d(9, 28));

        assertThat(weeks(3L)).isEqualTo(2);
        assertThat(longestWeeks(3L)).isEqualTo(2);
    }

    @Test
    void 운동_복구는_식단_스트릭과_최초_판정을_건드리지_않는다() {
        // T11
        startWithDiet(1L, 15, 16, 17);
        service.applyWeeklyResult(1L, d(9, 28), true);
        service.applyWeeklyResult(1L, d(10, 5), false);

        int dietBefore = dietDays(1L);
        int dietLongestBefore = dietLongest(1L);
        LocalDate dietLastBefore = growth(1L).getDietStreak().getLastJudgedOn();
        long dietRows = dailyJudgmentRepository.findAllByMemberIdOrderByGoalDateAsc(1L).size();

        service.recoverWeeklyResult(1L, d(10, 5));

        assertThat(weeks(1L)).isEqualTo(2);
        assertThat(dietDays(1L)).isEqualTo(dietBefore);
        assertThat(dietLongest(1L)).isEqualTo(dietLongestBefore);
        assertThat(growth(1L).getDietStreak().getLastJudgedOn()).isEqualTo(dietLastBefore);
        assertThat(dailyJudgmentRepository.findAllByMemberIdOrderByGoalDateAsc(1L))
                .hasSize((int) dietRows);
    }

    @Test
    void 주간_결과를_역순으로_받아도_날짜순과_같은_값이_된다() {
        // T12, W17
        service.start(1L, d(9, 28));
        service.applyWeeklyResult(1L, d(10, 12), true);
        service.applyWeeklyResult(1L, d(10, 5), true);
        service.applyWeeklyResult(1L, d(9, 28), true);

        service.start(2L, d(9, 28));
        service.applyWeeklyResult(2L, d(9, 28), true);
        service.applyWeeklyResult(2L, d(10, 5), true);
        service.applyWeeklyResult(2L, d(10, 12), true);

        assertThat(weeks(1L)).isEqualTo(weeks(2L)).isEqualTo(3);
        assertThat(longestWeeks(1L)).isEqualTo(longestWeeks(2L)).isEqualTo(3);
        assertThat(growth(1L).getWorkoutStreak().getLastJudgedOn())
                .isEqualTo(growth(2L).getWorkoutStreak().getLastJudgedOn())
                .isEqualTo(d(10, 12));
    }

    @Test
    void 복구해도_최고_기록은_줄지_않는다() {
        // 플랜 6장 2026-10-23 제안. 2.2절 15번의 불변식을 코드에 고정한다.
        // Streak.count는 저장된 이전 최고치를 들고 있지 않고 이력만으로 다시 세므로 회귀 위험이 있다
        service.start(1L, d(9, 28));
        service.applyWeeklyResult(1L, d(9, 28), true);
        service.applyWeeklyResult(1L, d(10, 5), true);
        service.applyWeeklyResult(1L, d(10, 12), false);
        service.applyWeeklyResult(1L, d(10, 19), true);

        int longestBefore = longestWeeks(1L);
        assertThat(longestBefore).isEqualTo(2);

        service.recoverWeeklyResult(1L, d(10, 12));

        assertThat(longestWeeks(1L)).isGreaterThanOrEqualTo(longestBefore).isEqualTo(4);
        assertThat(weeks(1L)).isEqualTo(4);
    }

    @Test
    void 복구가_커밋된_뒤_기존_조회가_저장값을_그대로_돌려준다() {
        // T18. 조회 응답 계약은 바뀌지 않는다. 복구로 달라진 값이 그대로 보인다
        service.start(1L, d(9, 28));
        service.applyWeeklyResult(1L, d(9, 28), true);
        service.applyWeeklyResult(1L, d(10, 5), false);
        service.applyWeeklyResult(1L, d(10, 12), true);

        GrowthSummary before = queryService.summary(1L);
        assertThat(before.started()).isTrue();
        assertThat(before.workout().getCurrent()).isEqualTo(1);

        service.recoverWeeklyResult(1L, d(10, 5));

        GrowthSummary after = queryService.summary(1L);
        assertThat(after.started()).isTrue();
        assertThat(after.workout().getCurrent()).isEqualTo(3);
        assertThat(after.workout().getLongest()).isEqualTo(3);
        assertThat(after.workout().getLastJudgedOn()).isEqualTo(d(10, 12));
        // 저장된 성장 기록과 조회 결과가 어긋나지 않는다
        assertThat(after.workout()).isEqualTo(growth(1L).getWorkoutStreak());
        assertThat(after.diet()).isEqualTo(growth(1L).getDietStreak());
    }
}

package com.ssafy.kkugi.domain.growth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;

import com.ssafy.kkugi.domain.growth.model.DailyJudgment;
import com.ssafy.kkugi.domain.growth.model.GrowthRecord;
import com.ssafy.kkugi.domain.growth.model.WeeklyJudgment;
import com.ssafy.kkugi.domain.growth.model.WeeklyResultKind;
import org.junit.jupiter.api.Test;

// 플랜 T30~T32. 판정 기록과 성장 기록 가운데 한쪽 저장이 실패하면 둘 다 취소되는지 실제 커밋·롤백으로 확인한다(모델 문서 3장).
class GrowthTransactionTest extends GrowthIntegrationTestSupport {

    @Test
    void 하루_판정_반영_중_성장_기록_저장이_실패하면_판정_기록도_남지_않는다() {
        startWithDiet(1L, 16, 17, 18);
        int versionBefore = growth(1L).getVersion();
        doThrow(new IllegalStateException("성장 기록 저장 실패"))
                .when(growthRecordRepository)
                .save(any(GrowthRecord.class));

        assertThatThrownBy(() -> service.applyDailyResult(1L, d(10, 19), true))
                .isInstanceOf(IllegalStateException.class);

        assertThat(dailyJudgmentRepository.existsByMemberIdAndGoalDate(1L, d(10, 19))).isFalse();
        assertThat(dietDays(1L)).isEqualTo(3);
        assertThat(growth(1L).getVersion()).isEqualTo(versionBefore);
    }

    @Test
    void 하루_판정_기록_저장이_실패하면_성장_기록도_바뀌지_않는다() {
        startWithDiet(1L, 16, 17, 18);
        int versionBefore = growth(1L).getVersion();
        doThrow(new IllegalStateException("판정 기록 저장 실패"))
                .when(dailyJudgmentRepository)
                .saveAndFlush(any(DailyJudgment.class));

        assertThatThrownBy(() -> service.applyDailyResult(1L, d(10, 19), true))
                .isInstanceOf(IllegalStateException.class);

        assertThat(dietDays(1L)).isEqualTo(3);
        assertThat(growth(1L).getVersion()).isEqualTo(versionBefore);
        assertThat(dailyJudgmentRepository.existsByMemberIdAndGoalDate(1L, d(10, 19))).isFalse();
    }

    @Test
    void 주간_판정_반영_중_성장_기록_저장이_실패하면_판정_기록도_남지_않는다() {
        service.start(1L, d(9, 28));
        service.applyWeeklyResult(1L, d(9, 28), true);
        service.applyWeeklyResult(1L, d(10, 5), true);
        doThrow(new IllegalStateException("성장 기록 저장 실패"))
                .when(growthRecordRepository)
                .save(any(GrowthRecord.class));

        assertThatThrownBy(() -> service.applyWeeklyResult(1L, d(10, 12), true))
                .isInstanceOf(IllegalStateException.class);

        assertThat(weeklyJudgmentRepository.existsByMemberIdAndWeekStartDate(1L, d(10, 12)))
                .isFalse();
        assertThat(growth(1L).getWorkoutStreak().getCurrent()).isEqualTo(2);
    }

    @Test
    void 주간_복구_중_성장_기록_저장이_실패하면_복구도_취소된다() {
        // S15P31E101-225 T16. 복구 경로도 판정 기록과 성장 기록을 한 트랜잭션에 쓴다
        service.start(1L, d(9, 28));
        service.applyWeeklyResult(1L, d(9, 28), true);
        service.applyWeeklyResult(1L, d(10, 5), false);
        int versionBefore = growth(1L).getVersion();
        doThrow(new IllegalStateException("성장 기록 저장 실패"))
                .when(growthRecordRepository)
                .save(any(GrowthRecord.class));

        assertThatThrownBy(() -> service.recoverWeeklyResult(1L, d(10, 5)))
                .isInstanceOf(IllegalStateException.class);

        WeeklyJudgment stored =
                weeklyJudgmentRepository.findByMemberIdAndWeekStartDate(1L, d(10, 5)).orElseThrow();
        assertThat(stored.isAchieved()).isFalse();
        assertThat(stored.getResultKind()).isEqualTo(WeeklyResultKind.INITIAL);
        assertThat(growth(1L).getWorkoutStreak().getCurrent()).isZero();
        assertThat(growth(1L).getVersion()).isEqualTo(versionBefore);
    }

    @Test
    void 주간_복구_기록_저장이_실패하면_성장_기록도_바뀌지_않는다() {
        // S15P31E101-225 T16의 반대 방향
        service.start(1L, d(9, 28));
        service.applyWeeklyResult(1L, d(9, 28), true);
        service.applyWeeklyResult(1L, d(10, 5), false);
        int versionBefore = growth(1L).getVersion();
        doThrow(new IllegalStateException("판정 기록 저장 실패"))
                .when(weeklyJudgmentRepository)
                .saveAndFlush(any(WeeklyJudgment.class));

        assertThatThrownBy(() -> service.recoverWeeklyResult(1L, d(10, 5)))
                .isInstanceOf(IllegalStateException.class);

        assertThat(growth(1L).getWorkoutStreak().getCurrent()).isZero();
        assertThat(growth(1L).getVersion()).isEqualTo(versionBefore);
    }
}

package com.ssafy.kkugi.domain.growth.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;

// 플랜 T15. 두 스트릭은 서로의 미달성에 영향을 받지 않는다(모델 문서 규칙 10).
class GrowthRecordTest {

    private static LocalDate d(int month, int day) {
        return LocalDate.of(2026, month, day);
    }

    private static final List<StreakEntry> DAILY =
            List.of(
                    new StreakEntry(d(10, 16), true),
                    new StreakEntry(d(10, 17), true),
                    new StreakEntry(d(10, 18), true),
                    new StreakEntry(d(10, 19), true));

    private static final List<StreakEntry> WEEKLY =
            List.of(
                    new StreakEntry(d(9, 28), true),
                    new StreakEntry(d(10, 5), true),
                    new StreakEntry(d(10, 12), true));

    private static GrowthRecord record() {
        GrowthRecord record = GrowthRecord.start(1L, d(9, 28), DAILY, WEEKLY);
        assertThat(record.getDietStreak().getCurrent()).isEqualTo(4);
        assertThat(record.getWorkoutStreak().getCurrent()).isEqualTo(3);
        return record;
    }

    @Test
    void 두_스트릭은_서로에게_영향을_주지_않는다() {
        GrowthRecord weeklyMissed = record();
        weeklyMissed.recountWorkout(
                List.of(
                        WEEKLY.get(0),
                        WEEKLY.get(1),
                        WEEKLY.get(2),
                        new StreakEntry(d(10, 19), false)));

        assertThat(weeklyMissed.getWorkoutStreak().getCurrent()).isZero();
        assertThat(weeklyMissed.getDietStreak().getCurrent()).isEqualTo(4);

        GrowthRecord dailyMissed = record();
        dailyMissed.recountDiet(
                List.of(
                        DAILY.get(0),
                        DAILY.get(1),
                        DAILY.get(2),
                        DAILY.get(3),
                        new StreakEntry(d(10, 20), false)));

        assertThat(dailyMissed.getDietStreak().getCurrent()).isZero();
        assertThat(dailyMissed.getWorkoutStreak().getCurrent()).isEqualTo(3);
    }
}

package com.ssafy.kkugi.domain.coaching.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

// 플랜 S15P31E101-258 T9. 어떤 주의 목표는 그 주 이하의 가장 늦은 행이다. 다른 회원 행은 보지 않는다.
@SpringBootTest
@Transactional
class WeeklyWorkoutGoalRepositoryTest {

    private static final LocalDate W1 = LocalDate.of(2026, 10, 26);

    @Autowired private WeeklyWorkoutGoalRepository repository;

    @Test
    void findsLatestRowAtOrBeforeWeek() {
        repository.save(WeeklyWorkoutGoal.firstWeek(1L, W1));
        repository.save(WeeklyWorkoutGoal.from(1L, W1.plusWeeks(1), WeeklyWorkoutGoalCount.of(3)));
        repository.save(WeeklyWorkoutGoal.from(1L, W1.plusWeeks(3), WeeklyWorkoutGoalCount.of(6)));
        repository.saveAndFlush(
                WeeklyWorkoutGoal.from(2L, W1.plusWeeks(2), WeeklyWorkoutGoalCount.of(7)));

        assertThat(latest(1L, W1.minusWeeks(1))).isNull();
        assertThat(latest(1L, W1)).isEqualTo(1);
        assertThat(latest(1L, W1.plusWeeks(2))).isEqualTo(3);
        assertThat(latest(1L, W1.plusWeeks(3))).isEqualTo(6);
        assertThat(latest(1L, W1.plusWeeks(9))).isEqualTo(6);
    }

    // 리뷰 R1 F1·R2 F2. 같은 회원·주의 행은 하나다. 첫 설정 경합의 재시도는 이 예외로 시작한다(서비스 T8)
    @Test
    void rejectsDuplicateMemberWeek() {
        repository.saveAndFlush(WeeklyWorkoutGoal.firstWeek(1L, W1));

        assertThatThrownBy(
                        () ->
                                repository.saveAndFlush(
                                        WeeklyWorkoutGoal.from(
                                                1L, W1, WeeklyWorkoutGoalCount.of(3))))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private Integer latest(long memberId, LocalDate week) {
        return repository
                .findFirstByMemberIdAndEffectiveWeekStartDateLessThanEqualOrderByEffectiveWeekStartDateDesc(
                        memberId, week)
                .map(goal -> goal.getTargetCount().getValue())
                .orElse(null);
    }
}

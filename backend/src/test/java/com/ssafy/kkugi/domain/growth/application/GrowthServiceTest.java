package com.ssafy.kkugi.domain.growth.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.ssafy.kkugi.domain.growth.model.DailyJudgment;
import com.ssafy.kkugi.domain.growth.model.GrowthRecord;
import com.ssafy.kkugi.domain.growth.model.WeeklyJudgment;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

// 플랜 T1·T2·T7·T8·T12~T14·T16·T17·T23~T29·T33. 날짜는 2026년 한국 시간 기준이다.
class GrowthServiceTest extends GrowthIntegrationTestSupport {

    @Test
    void 성장을_시작하면_식단_0일_운동_0주로_연다() {
        service.start(1L, d(10, 19));

        GrowthRecord record = growth(1L);
        assertThat(growthRecordRepository.count()).isEqualTo(1);
        assertThat(record.getStartedOn()).isEqualTo(d(10, 19));
        assertThat(record.getDietStreak().getCurrent()).isZero();
        assertThat(record.getDietStreak().getLongest()).isZero();
        assertThat(record.getWorkoutStreak().getCurrent()).isZero();
        assertThat(record.getWorkoutStreak().getLongest()).isZero();
    }

    @Test
    void 이미_시작한_회원의_시작_요청은_아무것도_바꾸지_않는다() {
        service.start(1L, d(10, 19));

        service.start(1L, d(10, 20));

        assertThat(growthRecordRepository.count()).isEqualTo(1);
        assertThat(growth(1L).getStartedOn()).isEqualTo(d(10, 19));
        assertThat(dietDays(1L)).isZero();
        assertThat(growth(1L).getWorkoutStreak().getCurrent()).isZero();
    }

    @Test
    void 이미_반영한_날짜의_결과를_다시_받으면_무시한다() {
        startWithDiet(1L, 16, 17, 18, 19);

        service.applyDailyResult(1L, d(10, 19), false);

        assertThat(dietDays(1L)).isEqualTo(4);
        assertThat(dailyJudgmentRepository.count()).isEqualTo(4);
        assertThat(dailyJudgmentRepository.findAllByMemberIdOrderByGoalDateAsc(1L))
                .filteredOn(j -> j.getGoalDate().equals(d(10, 19)))
                .singleElement()
                .extracting(DailyJudgment::isAchieved)
                .isEqualTo(true);
    }

    @Test
    void 가장_늦은_판정_날짜보다_이른_날짜의_달성도_반영한다() {
        startWithDiet(1L, 15, 16, 17, 19);
        assertThat(dietDays(1L)).isEqualTo(1);
        assertThat(dietLongest(1L)).isEqualTo(3);

        service.applyDailyResult(1L, d(10, 18), true);

        assertThat(dailyJudgmentRepository.existsByMemberIdAndGoalDate(1L, d(10, 18))).isTrue();
        assertThat(dietDays(1L)).isEqualTo(5);
        assertThat(dietLongest(1L)).isEqualTo(5);
        assertThat(growth(1L).getDietStreak().getLastJudgedOn()).isEqualTo(d(10, 19));
    }

    @Test
    void 받은_주_시작일을_그대로_쓴다() {
        service.start(1L, d(9, 28));
        service.applyWeeklyResult(1L, d(9, 28), true);
        service.applyWeeklyResult(1L, d(10, 5), true);
        assertThat(growth(1L).getWorkoutStreak().getCurrent()).isEqualTo(2);

        service.applyWeeklyResult(1L, d(10, 12), true);

        assertThat(weeklyJudgmentRepository.findAllByMemberIdOrderByWeekStartDateAsc(1L))
                .extracting(WeeklyJudgment::getWeekStartDate)
                .containsExactly(d(9, 28), d(10, 5), d(10, 12));
        assertThat(growth(1L).getWorkoutStreak().getCurrent()).isEqualTo(3);
        assertThat(growth(1L).getWorkoutStreak().getLastJudgedOn()).isEqualTo(d(10, 12));

        // 월요일이 아닌 값(10/14 수)도 월요일로 다시 맞추지 않고 받은 그대로 쓴다(리뷰 C5)
        service.start(2L, d(9, 28));
        service.applyWeeklyResult(2L, d(10, 14), true);

        assertThat(weeklyJudgmentRepository.findAllByMemberIdOrderByWeekStartDateAsc(2L))
                .extracting(WeeklyJudgment::getWeekStartDate)
                .containsExactly(d(10, 14));
        assertThat(growth(2L).getWorkoutStreak().getLastJudgedOn()).isEqualTo(d(10, 14));
    }

    @Test
    void 이미_반영한_주의_결과를_다시_받으면_무시한다() {
        service.start(1L, d(9, 28));
        service.applyWeeklyResult(1L, d(9, 28), true);
        service.applyWeeklyResult(1L, d(10, 5), true);
        service.applyWeeklyResult(1L, d(10, 12), true);

        service.applyWeeklyResult(1L, d(10, 12), false);

        assertThat(growth(1L).getWorkoutStreak().getCurrent()).isEqualTo(3);
        assertThat(weeklyJudgmentRepository.count()).isEqualTo(3);
        assertThat(weeklyJudgmentRepository.findAllByMemberIdOrderByWeekStartDateAsc(1L))
                .allMatch(WeeklyJudgment::isAchieved);
    }

    @Test
    void 가장_늦은_판정_주보다_이른_주의_달성도_반영한다() {
        service.start(1L, d(9, 28));
        service.applyWeeklyResult(1L, d(9, 28), true);
        service.applyWeeklyResult(1L, d(10, 5), true);
        service.applyWeeklyResult(1L, d(10, 19), true);
        assertThat(growth(1L).getWorkoutStreak().getCurrent()).isEqualTo(1);
        assertThat(growth(1L).getWorkoutStreak().getLongest()).isEqualTo(2);

        service.applyWeeklyResult(1L, d(10, 12), true);

        assertThat(weeklyJudgmentRepository.existsByMemberIdAndWeekStartDate(1L, d(10, 12)))
                .isTrue();
        assertThat(growth(1L).getWorkoutStreak().getCurrent()).isEqualTo(4);
        assertThat(growth(1L).getWorkoutStreak().getLongest()).isEqualTo(4);
        assertThat(growth(1L).getWorkoutStreak().getLastJudgedOn()).isEqualTo(d(10, 19));
    }

    @Test
    void 판정을_반영하면_성장_기록과_판정_기록이_함께_남는다() {
        service.start(1L, d(10, 19));

        service.applyDailyResult(1L, d(10, 19), true);

        assertThat(dietDays(1L)).isEqualTo(1);
        assertThat(dailyJudgmentRepository.findAllByMemberIdOrderByGoalDateAsc(1L))
                .singleElement()
                .satisfies(
                        j -> {
                            assertThat(j.getGoalDate()).isEqualTo(d(10, 19));
                            assertThat(j.isAchieved()).isTrue();
                        });
    }

    @Test
    void 성장_기록이_없는_회원의_판정_결과는_판정_기록으로_보관한다() {
        service.applyDailyResult(2L, d(10, 19), true);

        assertThat(growthRecordRepository.findByMemberId(2L)).isEmpty();
        assertThat(dailyJudgmentRepository.findAllByMemberIdOrderByGoalDateAsc(2L))
                .singleElement()
                .satisfies(
                        j -> {
                            assertThat(j.getGoalDate()).isEqualTo(d(10, 19));
                            assertThat(j.isAchieved()).isTrue();
                        });
    }

    @Test
    void 서로_다른_날짜의_판정이_동시에_도착해도_저장_순서와_무관하게_같은_스트릭이_된다() throws Exception {
        startWithDiet(1L, 16, 17, 18);
        startWithDiet(2L, 16, 17, 18);

        // 10/19가 먼저 저장되는 순서
        interleave(
                () -> service.applyDailyResult(1L, d(10, 19), true),
                () -> service.applyDailyResult(1L, d(10, 20), true),
                this::pauseAtGrowthSave);
        // 10/20이 먼저 저장되는 순서
        interleave(
                () -> service.applyDailyResult(2L, d(10, 20), true),
                () -> service.applyDailyResult(2L, d(10, 19), true),
                this::pauseAtGrowthSave);

        for (long memberId : new long[] {1L, 2L}) {
            assertThat(dietDays(memberId)).isEqualTo(5);
            assertThat(dietLongest(memberId)).isEqualTo(5);
            assertThat(growth(memberId).getDietStreak().getLastJudgedOn()).isEqualTo(d(10, 20));
            assertThat(dailyJudgmentRepository.existsByMemberIdAndGoalDate(memberId, d(10, 19)))
                    .isTrue();
            assertThat(dailyJudgmentRepository.existsByMemberIdAndGoalDate(memberId, d(10, 20)))
                    .isTrue();
        }
    }

    @Test
    void 하루_판정과_주간_판정이_동시에_도착해도_두_스트릭이_모두_반영된다() throws Exception {
        for (long memberId : new long[] {1L, 2L}) {
            startWithDiet(memberId, 15, 16, 17);
            service.applyWeeklyResult(memberId, d(9, 28), true);
            service.applyWeeklyResult(memberId, d(10, 5), true);
        }

        interleave(
                () -> service.applyDailyResult(1L, d(10, 18), true),
                () -> service.applyWeeklyResult(1L, d(10, 12), true),
                this::pauseAtGrowthSave);
        interleave(
                () -> service.applyWeeklyResult(2L, d(10, 12), true),
                () -> service.applyDailyResult(2L, d(10, 18), true),
                this::pauseAtGrowthSave);

        for (long memberId : new long[] {1L, 2L}) {
            assertThat(dietDays(memberId)).isEqualTo(4);
            assertThat(growth(memberId).getWorkoutStreak().getCurrent()).isEqualTo(3);
            assertThat(dailyJudgmentRepository.existsByMemberIdAndGoalDate(memberId, d(10, 18)))
                    .isTrue();
            assertThat(
                            weeklyJudgmentRepository.existsByMemberIdAndWeekStartDate(
                                    memberId, d(10, 12)))
                    .isTrue();
        }
    }

    @Test
    void 버전_충돌이_상한을_넘으면_오류를_올린다() {
        startWithDiet(1L, 16, 17, 18);
        int versionBefore = growth(1L).getVersion();
        // 전제를 만들 때의 저장 호출은 세지 않는다
        clearInvocations(growthRecordRepository);
        doThrow(new ObjectOptimisticLockingFailureException(GrowthRecord.class, 1L))
                .when(growthRecordRepository)
                .save(any(GrowthRecord.class));

        assertThatThrownBy(() -> service.applyDailyResult(1L, d(10, 19), true))
                .isInstanceOf(OptimisticLockingFailureException.class);

        verify(growthRecordRepository, times(1 + GrowthService.MAX_RETRIES))
                .save(any(GrowthRecord.class));
        assertThat(dailyJudgmentRepository.existsByMemberIdAndGoalDate(1L, d(10, 19))).isFalse();
        assertThat(dietDays(1L)).isEqualTo(3);
        assertThat(growth(1L).getVersion()).isEqualTo(versionBefore);
    }

    @Test
    void 늦게_도착한_미달성은_현재_스트릭을_줄이지_않는다() {
        startWithDiet(1L, 15, 16, 17, 19, 20);
        assertThat(dietDays(1L)).isEqualTo(2);

        service.applyDailyResult(1L, d(10, 18), false);

        assertThat(dailyJudgmentRepository.existsByMemberIdAndGoalDate(1L, d(10, 18))).isTrue();
        assertThat(dietDays(1L)).isEqualTo(2);
        assertThat(dietLongest(1L)).isEqualTo(3);
        assertThat(growth(1L).getDietStreak().getLastJudgedOn()).isEqualTo(d(10, 20));
    }

    @Test
    void 도착_순서가_달라도_같은_기록이면_같은_스트릭이_된다() {
        startWithDiet(1L, 15, 16, 17, 18, 19);
        startWithDiet(3L, 19, 15, 17, 16, 18);

        for (long memberId : new long[] {1L, 3L}) {
            assertThat(dietDays(memberId)).isEqualTo(5);
            assertThat(dietLongest(memberId)).isEqualTo(5);
            assertThat(growth(memberId).getDietStreak().getLastJudgedOn()).isEqualTo(d(10, 19));
        }
    }

    @Test
    void 스트릭을_바꾸지_않는_결과도_동시에_온_다른_결과의_셈에_들어간다() throws Exception {
        startWithDiet(1L, 1, 2, 3, 6, 8);
        startWithDiet(2L, 1, 2, 3, 6, 8);
        assertThat(dietDays(1L)).isEqualTo(1);
        assertThat(dietLongest(1L)).isEqualTo(3);

        // 10/5만으로는 스트릭 값이 바뀌지 않는다. 10/5가 먼저 저장되는 순서가 버전 강제 증가를 확인한다
        interleave(
                () -> service.applyDailyResult(1L, d(10, 5), true),
                () -> service.applyDailyResult(1L, d(10, 7), true),
                this::pauseAtGrowthSave);
        interleave(
                () -> service.applyDailyResult(2L, d(10, 7), true),
                () -> service.applyDailyResult(2L, d(10, 5), true),
                this::pauseAtGrowthSave);

        for (long memberId : new long[] {1L, 2L}) {
            assertThat(dietDays(memberId)).isEqualTo(4);
            assertThat(dietLongest(memberId)).isEqualTo(4);
        }
    }

    @Test
    void 성장을_시작하면_먼저_보관한_판정_기록으로_스트릭을_센다() {
        service.applyDailyResult(2L, d(10, 19), true);

        service.start(2L, d(10, 19));

        assertThat(dietDays(2L)).isEqualTo(1);
        assertThat(dietLongest(2L)).isEqualTo(1);
        assertThat(growth(2L).getWorkoutStreak().getCurrent()).isZero();
    }

    @Test
    void 같은_날짜의_결과가_동시에_두_번_도착해도_한_번만_반영된다() throws Exception {
        startWithDiet(1L, 16, 17, 18);

        interleave(
                () -> service.applyDailyResult(1L, d(10, 19), true),
                () -> service.applyDailyResult(1L, d(10, 19), true),
                answer ->
                        doAnswer(answer)
                                .when(dailyJudgmentRepository)
                                .existsByMemberIdAndGoalDate(anyLong(), any(LocalDate.class)));

        assertThat(dailyJudgmentRepository.findAllByMemberIdOrderByGoalDateAsc(1L))
                .filteredOn(j -> j.getGoalDate().equals(d(10, 19)))
                .hasSize(1);
        assertThat(dietDays(1L)).isEqualTo(4);
    }

    @Test
    void 같은_회원의_성장_시작이_동시에_두_번_와도_오류_없이_하나만_남는다() throws Exception {
        // 둘 다 "성장 기록 없음"을 확인한 뒤 한쪽이 먼저 커밋한다. 뒤쪽은 유일 제약에 걸리지만 이미 시작된 것으로 본다(리뷰 C2)
        interleave(
                () -> service.start(1L, d(10, 19)),
                () -> service.start(1L, d(10, 20)),
                answer ->
                        doAnswer(answer).when(growthRecordRepository).existsByMemberId(anyLong()));

        assertThat(growthRecordRepository.count()).isEqualTo(1);
        assertThat(growth(1L).getStartedOn()).isEqualTo(d(10, 19));
    }

    @Test
    void 성장_기록이_없을_때_받은_주간_결과도_보관했다가_시작할_때_센다() {
        // 리뷰 C3. 규칙 13의 주간 경로
        service.applyWeeklyResult(2L, d(9, 28), true);
        service.applyWeeklyResult(2L, d(10, 5), true);
        assertThat(growthRecordRepository.findByMemberId(2L)).isEmpty();
        assertThat(weeklyJudgmentRepository.findAllByMemberIdOrderByWeekStartDateAsc(2L))
                .hasSize(2);

        service.start(2L, d(10, 5));

        assertThat(growth(2L).getWorkoutStreak().getCurrent()).isEqualTo(2);
        assertThat(growth(2L).getWorkoutStreak().getLongest()).isEqualTo(2);
        assertThat(dietDays(2L)).isZero();
    }

    @Test
    void 같은_주의_결과가_동시에_두_번_도착해도_한_번만_반영된다() throws Exception {
        // 리뷰 C3. 주간 경로의 "이미 반영됨" 판단이 주간 판정 기록을 본다
        service.start(1L, d(9, 28));
        service.applyWeeklyResult(1L, d(9, 28), true);
        service.applyWeeklyResult(1L, d(10, 5), true);

        interleave(
                () -> service.applyWeeklyResult(1L, d(10, 12), true),
                () -> service.applyWeeklyResult(1L, d(10, 12), true),
                answer ->
                        doAnswer(answer)
                                .when(weeklyJudgmentRepository)
                                .existsByMemberIdAndWeekStartDate(anyLong(), any(LocalDate.class)));

        assertThat(weeklyJudgmentRepository.findAllByMemberIdOrderByWeekStartDateAsc(1L))
                .filteredOn(j -> j.getWeekStartDate().equals(d(10, 12)))
                .hasSize(1);
        assertThat(growth(1L).getWorkoutStreak().getCurrent()).isEqualTo(3);
    }

    @Test
    void 중복이_아닌_무결성_위반은_오류로_올린다() {
        // 리뷰 C4. 유일 제약 위반처럼 보여도 그 날짜 기록이 실제로 없으면 "이미 반영됨"으로 삼키지 않는다
        startWithDiet(1L, 16, 17, 18);
        doThrow(new DataIntegrityViolationException("다른 제약 위반"))
                .when(dailyJudgmentRepository)
                .saveAndFlush(any(DailyJudgment.class));

        assertThatThrownBy(() -> service.applyDailyResult(1L, d(10, 19), true))
                .isInstanceOf(DataIntegrityViolationException.class);

        assertThat(dailyJudgmentRepository.existsByMemberIdAndGoalDate(1L, d(10, 19))).isFalse();
        assertThat(dietDays(1L)).isEqualTo(3);
    }

    /** 두 반영이 각자 상대의 판정 기록 없이 스트릭을 센 뒤, 커밋하기 전 지점에서 엇갈리게 한다. */
    private void pauseAtGrowthSave(org.mockito.stubbing.Answer<Object> answer) {
        doAnswer(answer).when(growthRecordRepository).save(any(GrowthRecord.class));
    }
}

package com.ssafy.kkugi.domain.coaching.application;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;

import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutGoalRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

// 플랜 S15P31E101-258 T2~T8, T6b. 정책 1장 2·3과 W02·W03. 이번 주는 대역으로 정한다.
// 테스트를 트랜잭션으로 감싸지 않아 서비스가 실제처럼 트랜잭션 밖에서 쓰고 다시 시도한다. 만든 행은 끝나고 지운다.
@SpringBootTest
class WeeklyWorkoutGoalServiceTest {

    private static final long MEMBER = 970_001L;
    private static final long OTHER = 970_002L;

    /** 2026-10-26은 월요일이다. */
    private static final LocalDate W1 = LocalDate.of(2026, 10, 26);

    @Autowired private WeeklyWorkoutGoalService service;
    @Autowired private WeeklyWorkoutGoalRepository repository;
    @MockitoSpyBean private WeeklyWorkoutGoalWriter writer;
    @MockitoBean private CoachingToday today;

    @AfterEach
    void cleanUp() {
        repository.deleteAll(
                repository.findAll().stream()
                        .filter(g -> g.getMemberId() == MEMBER || g.getMemberId() == OTHER)
                        .toList());
    }

    private void onWeek(LocalDate weekStart) {
        given(today.weekStart()).willReturn(weekStart);
    }

    @Test
    void firstSettingAppliesOneThisWeek() {
        onWeek(W1);

        WeeklyWorkoutGoalView view = service.set(MEMBER, 7);

        assertThat(view.configured()).isTrue();
        assertThat(view.thisWeek()).isEqualTo(new WeeklyWorkoutTarget(W1, 1, true));
        assertThat(view.nextWeek()).isEqualTo(new WeeklyWorkoutTarget(W1.plusWeeks(1), 7, false));
    }

    @Test
    void changeAppliesFromNextWeek() {
        onWeek(W1.minusWeeks(1));
        service.set(MEMBER, 3);
        onWeek(W1);

        service.set(MEMBER, 2);
        WeeklyWorkoutGoalView view = service.set(MEMBER, 4);

        assertThat(view.thisWeek()).isEqualTo(new WeeklyWorkoutTarget(W1, 3, false));
        assertThat(view.nextWeek()).isEqualTo(new WeeklyWorkoutTarget(W1.plusWeeks(1), 4, false));
    }

    @Test
    void firstWeekIsNotRepeated() {
        onWeek(W1);
        service.set(MEMBER, 3);

        WeeklyWorkoutGoalView sameWeek = service.set(MEMBER, 5);

        assertThat(sameWeek.thisWeek()).isEqualTo(new WeeklyWorkoutTarget(W1, 1, true));
        assertThat(sameWeek.nextWeek().targetCount()).isEqualTo(5);

        onWeek(W1.plusWeeks(2));
        WeeklyWorkoutGoalView later = service.set(MEMBER, 6);

        assertThat(later.thisWeek()).isEqualTo(new WeeklyWorkoutTarget(W1.plusWeeks(2), 5, false));
        assertThat(rows()).isEqualTo(3);
    }

    @Test
    void firstSettingWithOne() {
        onWeek(W1);

        WeeklyWorkoutGoalView view = service.set(MEMBER, 1);

        assertThat(view.thisWeek()).isEqualTo(new WeeklyWorkoutTarget(W1, 1, true));
        assertThat(view.nextWeek()).isEqualTo(new WeeklyWorkoutTarget(W1.plusWeeks(1), 1, false));
    }

    @Test
    void changeToCurrentValueKeepsResult() {
        onWeek(W1.minusWeeks(1));
        service.set(MEMBER, 3);
        onWeek(W1);
        service.set(MEMBER, 4);

        WeeklyWorkoutGoalView view = service.set(MEMBER, 3);

        assertThat(view.thisWeek().targetCount()).isEqualTo(3);
        assertThat(view.nextWeek().targetCount()).isEqualTo(3);
    }

    @Test
    void nextWeekRowBecomesThisWeek() {
        onWeek(W1);
        service.set(MEMBER, 5);
        onWeek(W1.plusWeeks(1));

        WeeklyWorkoutGoalView view = service.get(MEMBER);

        assertThat(view.thisWeek()).isEqualTo(new WeeklyWorkoutTarget(W1.plusWeeks(1), 5, false));
        assertThat(view.nextWeek()).isEqualTo(new WeeklyWorkoutTarget(W1.plusWeeks(2), 5, false));
    }

    @Test
    void targetForPastWeekIsKept() {
        onWeek(W1);
        service.set(MEMBER, 3);
        onWeek(W1.plusWeeks(2));
        service.set(MEMBER, 6);

        assertThat(service.targetFor(MEMBER, W1.minusWeeks(1))).isEmpty();
        assertThat(service.targetFor(MEMBER, W1)).contains(new WeeklyWorkoutTarget(W1, 1, true));
        assertThat(service.targetFor(MEMBER, W1.plusWeeks(1)).orElseThrow().targetCount())
                .isEqualTo(3);
        assertThat(service.targetFor(MEMBER, W1.plusWeeks(2)).orElseThrow().targetCount())
                .isEqualTo(3);
        assertThat(service.targetFor(MEMBER, W1.plusWeeks(3)).orElseThrow().targetCount())
                .isEqualTo(6);
    }

    @Test
    void notConfigured() {
        onWeek(W1);
        service.set(OTHER, 3);

        WeeklyWorkoutGoalView view = service.get(MEMBER);

        assertThat(view.configured()).isFalse();
        assertThat(view.thisWeek()).isNull();
        assertThat(view.nextWeek()).isNull();
    }

    @Test
    void concurrentFirstSettingGrantsFirstWeekOnce() {
        // 다른 요청이 먼저 첫 설정을 커밋한 것처럼, 이 요청의 첫 시도만 유일 제약에 걸리게 한다
        onWeek(W1);
        service.set(MEMBER, 3);
        doThrow(new DataIntegrityViolationException("첫 설정 경합"))
                .doCallRealMethod()
                .when(writer)
                .apply(anyLong(), any(), any());

        WeeklyWorkoutGoalView view = service.set(MEMBER, 4);

        assertThat(view.thisWeek()).isEqualTo(new WeeklyWorkoutTarget(W1, 1, true));
        assertThat(view.nextWeek().targetCount()).isEqualTo(4);
        assertThat(rows()).isEqualTo(2);
    }

    @Test
    void retryAcrossWeekBoundaryKeepsFirstWeek() {
        // 리뷰 R1 F6·R2 F1. 일요일에 시작한 첫 설정이 경합으로 다시 시도하는 사이 월요일 요청이 첫 설정을 마쳤다.
        // 일요일 요청의 "다음 주"는 월요일 요청이 만든 첫 주 행이므로 고치지 않는다
        onWeek(W1.plusWeeks(1));
        service.set(MEMBER, 3);
        onWeek(W1);

        service.set(MEMBER, 6);

        onWeek(W1.plusWeeks(1));
        WeeklyWorkoutGoalView view = service.get(MEMBER);
        assertThat(view.thisWeek()).isEqualTo(new WeeklyWorkoutTarget(W1.plusWeeks(1), 1, true));
        assertThat(view.nextWeek().targetCount()).isEqualTo(3);
    }

    @Test
    void weekBoundaryIsSeoulMonday() {
        // 한국 시간 일요일 23:59:59는 UTC 일요일 14:59:59, 월요일 00:00은 UTC 일요일 15:00이다
        CoachingToday sundayNight =
                new CoachingToday(
                        Clock.fixed(Instant.parse("2026-11-01T14:59:59Z"), ZoneOffset.UTC));
        CoachingToday mondayMidnight =
                new CoachingToday(
                        Clock.fixed(Instant.parse("2026-11-01T15:00:00Z"), ZoneOffset.UTC));

        assertThat(sundayNight.weekStart()).isEqualTo(W1);
        assertThat(mondayMidnight.weekStart()).isEqualTo(W1.plusWeeks(1));
    }

    private long rows() {
        return repository.findAll().stream().filter(g -> g.getMemberId() == MEMBER).count();
    }
}

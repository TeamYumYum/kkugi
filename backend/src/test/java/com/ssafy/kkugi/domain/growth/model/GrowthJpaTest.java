package com.ssafy.kkugi.domain.growth.model;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

// 플랜 T18~T20. H2(MySQL 호환)에서 유일 제약을 확인한다. MySQL 적용은 compose 대체 검증으로 본다.
@SpringBootTest
@Transactional
class GrowthJpaTest {

    private static final LocalDate DAY = LocalDate.of(2026, 10, 19);
    private static final LocalDate WEEK = LocalDate.of(2026, 10, 12);

    @Autowired private GrowthRecordRepository growthRecordRepository;
    @Autowired private DailyJudgmentRepository dailyJudgmentRepository;
    @Autowired private WeeklyJudgmentRepository weeklyJudgmentRepository;

    @Test
    void 회원당_성장_기록은_하나다() {
        growthRecordRepository.saveAndFlush(GrowthRecord.start(1L, DAY, List.of(), List.of()));

        assertThatThrownBy(
                        () ->
                                growthRecordRepository.saveAndFlush(
                                        GrowthRecord.start(1L, DAY, List.of(), List.of())))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void 회원과_날짜당_하루_판정_기록은_하나다() {
        dailyJudgmentRepository.saveAndFlush(DailyJudgment.record(1L, DAY, true));

        assertThatThrownBy(
                        () ->
                                dailyJudgmentRepository.saveAndFlush(
                                        DailyJudgment.record(1L, DAY, false)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void 회원과_주당_주간_판정_기록은_하나다() {
        weeklyJudgmentRepository.saveAndFlush(WeeklyJudgment.record(1L, WEEK, true));

        assertThatThrownBy(
                        () ->
                                weeklyJudgmentRepository.saveAndFlush(
                                        WeeklyJudgment.record(1L, WEEK, false)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }
}

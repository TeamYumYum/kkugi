package com.ssafy.kkugi.domain.growth.application;

import com.ssafy.kkugi.domain.growth.model.DailyJudgment;
import com.ssafy.kkugi.domain.growth.model.DailyJudgmentRepository;
import com.ssafy.kkugi.domain.growth.model.GrowthRecord;
import com.ssafy.kkugi.domain.growth.model.GrowthRecordRepository;
import com.ssafy.kkugi.domain.growth.model.Streak;
import com.ssafy.kkugi.domain.growth.model.StreakEntry;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 성장 조회(REQ-GROWTH-11). 저장된 스트릭을 그대로 돌려주고 다시 세지 않는다. 끊김은 Coaching의 미달성 판정으로만 일어난다(ADR-0015). 성장 기록과
 * 이번 주 판정 기록이 서로 다른 시점의 값이 되지 않게 한 읽기 트랜잭션에서 읽는다(플랜 S15P31E101-143 설계 결정 3·6).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class GrowthQueryService {

    private final GrowthRecordRepository growthRecordRepository;
    private final DailyJudgmentRepository dailyJudgmentRepository;
    private final GrowthToday today;

    /** 성장 기록이 없어도 빈 결과를 돌려준다. 보관된 이번 주 판정 기록은 그대로 보인다(설계 결정 2·4, 모델 문서 규칙 13). */
    public GrowthSummary summary(Long memberId) {
        LocalDate to = today.get();
        LocalDate from = to.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        List<StreakEntry> thisWeek =
                dailyJudgmentRepository
                        .findAllByMemberIdAndGoalDateBetweenOrderByGoalDateAsc(memberId, from, to)
                        .stream()
                        .map(DailyJudgment::toEntry)
                        .toList();
        Optional<GrowthRecord> growth = growthRecordRepository.findByMemberId(memberId);
        return growth.map(
                        record ->
                                new GrowthSummary(
                                        true,
                                        record.getStartedOn(),
                                        record.getDietStreak(),
                                        thisWeek,
                                        record.getWorkoutStreak()))
                .orElseGet(
                        () ->
                                new GrowthSummary(
                                        false, null, Streak.empty(), thisWeek, Streak.empty()));
    }
}

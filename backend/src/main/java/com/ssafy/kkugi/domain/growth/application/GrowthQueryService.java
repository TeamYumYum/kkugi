package com.ssafy.kkugi.domain.growth.application;

import com.ssafy.kkugi.domain.growth.model.BadgeRepository;
import com.ssafy.kkugi.domain.growth.model.DailyJudgment;
import com.ssafy.kkugi.domain.growth.model.DailyJudgmentRepository;
import com.ssafy.kkugi.domain.growth.model.GrowthRecord;
import com.ssafy.kkugi.domain.growth.model.GrowthRecordRepository;
import com.ssafy.kkugi.domain.growth.model.MemberBadgeRepository;
import com.ssafy.kkugi.domain.growth.model.Streak;
import com.ssafy.kkugi.domain.growth.model.StreakEntry;
import com.ssafy.kkugi.domain.growth.model.WeeklyJudgment;
import com.ssafy.kkugi.domain.growth.model.WeeklyJudgmentRepository;
import com.ssafy.kkugi.domain.growth.model.WeeklyResultKind;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/**
 * 성장 조회(REQ-GROWTH-11). 저장된 스트릭을 그대로 돌려주고 다시 세지 않는다. 끊김은 Coaching의 미달성 판정으로만 일어난다(ADR-0015). 성장 기록과
 * 이번 주 판정 기록이 서로 다른 시점의 값이 되지 않게 한 읽기 트랜잭션에서 읽는다(플랜 S15P31E101-143 설계 결정 3·6).
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public class GrowthQueryService {

    private final GrowthRecordRepository growthRecordRepository;
    private final DailyJudgmentRepository dailyJudgmentRepository;
    private final WeeklyJudgmentRepository weeklyJudgmentRepository;
    private final BadgeRepository badgeRepository;
    private final MemberBadgeRepository memberBadgeRepository;
    private final GrowthToday today;

    /** 성장 기록이 없어도 빈 결과를 돌려준다. 보관된 이번 주 판정 기록은 그대로 보인다(설계 결정 2·4, 모델 문서 규칙 13). */
    public GrowthSummary summary(Long memberId) {
        LocalDate to = today.get();
        LocalDate monday = monday(to);
        Optional<GrowthRecord> growth = growthRecordRepository.findByMemberId(memberId);
        LocalDate pathFrom = growth.map(g -> max(g.getStartedOn(), to.minusDays(30))).orElse(to);
        LocalDate readFrom = pathFrom.isBefore(monday) ? pathFrom : monday;
        List<StreakEntry> daily =
                dailyJudgmentRepository
                        .findAllByMemberIdAndGoalDateBetweenOrderByGoalDateAsc(
                                memberId, readFrom, to)
                        .stream()
                        .map(DailyJudgment::toEntry)
                        .toList();
        List<StreakEntry> thisWeek = daily.stream().filter(e -> !e.on().isBefore(monday)).toList();
        List<GrowthBadge> badges = badges(memberId);
        return growth.map(
                        record ->
                                new GrowthSummary(
                                        true,
                                        record.getStartedOn(),
                                        record.getDietStreak(),
                                        thisWeek,
                                        record.getWorkoutStreak(),
                                        to,
                                        badges,
                                        path(memberId, pathFrom, to, daily)))
                .orElseGet(
                        () ->
                                new GrowthSummary(
                                        false,
                                        null,
                                        Streak.empty(),
                                        thisWeek,
                                        Streak.empty(),
                                        to,
                                        badges,
                                        GrowthPath.empty()));
    }

    private List<GrowthBadge> badges(Long memberId) {
        Map<Long, LocalDateTime> earned =
                memberBadgeRepository.findAllByMemberIdOrderByIdAsc(memberId).stream()
                        .collect(Collectors.toMap(b -> b.getBadge().getId(), b -> b.getEarnedAt()));
        return badgeRepository.findAllByOrderByCategoryAscThresholdAscCodeAsc().stream()
                .map(
                        b ->
                                new GrowthBadge(
                                        b.getCode(),
                                        b.getName(),
                                        b.getDescription(),
                                        b.getCategory(),
                                        b.getConditionKind(),
                                        b.getThreshold(),
                                        earned.containsKey(b.getId())
                                                ? earned.get(b.getId())
                                                        .atOffset(ZoneOffset.ofHours(9))
                                                : null))
                .toList();
    }

    private GrowthPath path(Long memberId, LocalDate from, LocalDate to, List<StreakEntry> daily) {
        if (from.isAfter(to)) return GrowthPath.empty();
        Map<LocalDate, Boolean> byDate =
                daily.stream().collect(Collectors.toMap(StreakEntry::on, StreakEntry::achieved));
        List<GrowthPath.Day> days =
                from.datesUntil(to.plusDays(1))
                        .map(date -> new GrowthPath.Day(date, byDate.get(date)))
                        .toList();
        Map<LocalDate, WeeklyJudgment> byWeek =
                weeklyJudgmentRepository
                        .findAllByMemberIdAndWeekStartDateBetweenOrderByWeekStartDateAsc(
                                memberId, monday(from), monday(to))
                        .stream()
                        .collect(
                                Collectors.toMap(
                                        WeeklyJudgment::getWeekStartDate, Function.identity()));
        var weeks = new ArrayList<GrowthPath.Week>();
        for (LocalDate week = monday(from); !week.isAfter(monday(to)); week = week.plusWeeks(1)) {
            WeeklyJudgment judgment = byWeek.get(week);
            weeks.add(
                    new GrowthPath.Week(
                            week,
                            judgment == null ? null : judgment.isAchieved(),
                            judgment != null
                                    && judgment.getResultKind() == WeeklyResultKind.RECOVERY));
        }
        return new GrowthPath(from, to, days, weeks);
    }

    private static LocalDate monday(LocalDate date) {
        return date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    }

    private static LocalDate max(LocalDate left, LocalDate right) {
        return left.isAfter(right) ? left : right;
    }
}

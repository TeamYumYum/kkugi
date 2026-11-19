package com.ssafy.kkugi.domain.coaching.application;

import com.ssafy.kkugi.domain.coaching.model.CoachingPlan;
import com.ssafy.kkugi.domain.coaching.model.CoachingPlanRepository;
import com.ssafy.kkugi.domain.coaching.model.DailyGoal;
import com.ssafy.kkugi.domain.coaching.model.DailyGoalRepository;
import com.ssafy.kkugi.domain.coaching.model.MacroRatio;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReport;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportCalculator;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportCalculator.Day;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportCalculator.Figures;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportCalculator.WeightEntry;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportCalculator.WorkoutResult;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.Comment;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportContent.CommentSource;
import com.ssafy.kkugi.domain.coaching.model.WeeklyReportRepository;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutJudgment;
import com.ssafy.kkugi.domain.coaching.model.WeeklyWorkoutJudgmentRepository;
import com.ssafy.kkugi.domain.coaching.model.WeightRecordRepository;
import com.ssafy.kkugi.domain.meal.application.DailyNutritionView;
import com.ssafy.kkugi.domain.meal.application.MealQueryService;
import com.ssafy.kkugi.domain.member.application.MemberSyntheticQueryService;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;

/**
 * 지난주 주간 리포트를 만든다(REQ-COACH-09, 모델 문서 2.2 주간 리포트, S15P31E101-460 D3·D6·D7).
 *
 * <p>대상은 첫 계획 버전 시작일이 그 주 일요일 이하인 회원이다. 인공 회원(S15P31E101-791)은 제외한다. 이미 리포트가 있는 회원은 건너뛴다. 숫자를 계산한 뒤
 * 회원마다 바로 AI 코멘트를 받고, 받지 못하면 정해 둔 문구로 저장한다. 다시 부르지 않는다. AI 호출은 트랜잭션 밖에서 하고 저장만 회원마다 새 트랜잭션으로 한다. 한
 * 회원이 실패해도 다음 회원으로 간다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WeeklyReportService {

    /** 기간 안 기록이 있는데 AI 코멘트를 받지 못했을 때의 문구. 숫자를 쓰지 않는다(Q-COACH-14). */
    static final String FIXED_COMMENT = "지난주도 기록을 남기느라 수고했어요. 이번 주에도 한 끼씩 꾸준히 기록해 봐요.";

    /** 기간 안 기록이 하나도 없을 때의 문구. 이때는 AI를 부르지 않는다. */
    static final String NO_RECORD_COMMENT = "지난주에는 남긴 기록이 없었어요. 이번 주에는 한 끼부터 가볍게 기록해 봐요.";

    private final WeeklyReportRepository reports;
    private final CoachingPlanRepository plans;
    private final DailyGoalRepository dailyGoals;
    private final WeightRecordRepository weights;
    private final WeeklyWorkoutJudgmentRepository judgments;
    private final MealQueryService meals;
    private final WeeklyReportCommentWriter commentWriter;
    private final WeeklyReportWriter writer;
    private final MemberSyntheticQueryService syntheticMembers;
    private final CoachingToday today;

    /** 지난주(한국 시간) 리포트를 만든다. 새로 만든 수를 돌려준다. */
    public int createLastWeek() {
        return createFor(today.weekStart().minusWeeks(1));
    }

    /** 그 주 리포트를 대상 회원마다 만든다. 이미 있으면 건너뛴다. 새로 만든 수를 돌려준다. */
    public int createFor(LocalDate weekStart) {
        int created = 0;
        // ponytail: 회원마다 존재 확인과 조회를 따로 한다. 회원이 많아지면 리포트 없는 회원만 고르는 쿼리로 바꾼다
        for (Long memberId : plans.findMemberIdsStartedOnOrBefore(weekStart.plusDays(6))) {
            try {
                if (create(memberId, weekStart)) {
                    created++;
                }
            } catch (RuntimeException e) {
                log.error("주간 리포트를 만들지 못했다. memberId={}, weekStart={}", memberId, weekStart, e);
            }
        }
        return created;
    }

    /** 한 회원·한 주의 리포트를 만든다. 이미 있거나 동시에 다른 쪽이 먼저 만들었으면 거짓이다. */
    public boolean create(long memberId, LocalDate weekStart) {
        if (reports.existsByMemberIdAndWeekStartDate(memberId, weekStart)) {
            return false;
        }
        List<CoachingPlan> versions = reportPlans(memberId);
        if (!isTarget(versions, weekStart)) {
            return false;
        }
        LocalDate weekEnd = weekStart.plusDays(6);
        LocalDate onboardedOn = versions.getFirst().getStartedOn();
        LocalDate periodStart = onboardedOn.isAfter(weekStart) ? onboardedOn : weekStart;
        int periodDays = (int) ChronoUnit.DAYS.between(periodStart, weekEnd) + 1;
        boolean firstWeek = !onboardedOn.isBefore(weekStart);

        Figures figures =
                WeeklyReportCalculator.calculate(
                        periodDays,
                        days(memberId, versions, periodStart, weekEnd),
                        workout(memberId, weekStart),
                        weights
                                .findByMemberIdAndRecordedOnBetweenOrderByRecordedOnAsc(
                                        memberId, periodStart, weekEnd)
                                .stream()
                                .map(
                                        w ->
                                                new WeightEntry(
                                                        w.getRecordedOn(),
                                                        w.getWeight().getValue()))
                                .toList());
        CoachingPlan latest = versionOn(versions, weekEnd).orElse(versions.getLast());
        Comment comment = comment(memberId, figures, periodDays, firstWeek, latest);
        try {
            writer.write(
                    WeeklyReport.of(
                            memberId, weekStart, periodStart, figures.withComment(comment)));
            return true;
        } catch (DataIntegrityViolationException e) {
            // 같은 회원·주를 다른 실행이 먼저 저장했다. 유일 키가 한쪽만 남긴다
            log.info("주간 리포트가 이미 있어 건너뛴다. memberId={}, weekStart={}", memberId, weekStart);
            return false;
        }
    }

    /** 그 주 리포트의 대상 회원인가. 계획 버전이 있고 첫 시작일(온보딩일)이 그 주 일요일 이하인 회원이다. */
    public boolean isTarget(long memberId, LocalDate weekStart) {
        return isTarget(reportPlans(memberId), weekStart);
    }

    private List<CoachingPlan> reportPlans(long memberId) {
        if (syntheticMembers.isSynthetic(memberId)) {
            return List.of();
        }
        return plans.findByMemberIdOrderByStartedOnAscIdAsc(memberId);
    }

    private static boolean isTarget(List<CoachingPlan> versions, LocalDate weekStart) {
        return !versions.isEmpty()
                && !versions.getFirst().getStartedOn().isAfter(weekStart.plusDays(6));
    }

    private List<Day> days(
            long memberId, List<CoachingPlan> versions, LocalDate from, LocalDate to) {
        Map<LocalDate, DailyGoal> goals =
                dailyGoals.findByMemberIdAndGoalDateBetween(memberId, from, to).stream()
                        .collect(Collectors.toMap(DailyGoal::getGoalDate, Function.identity()));
        List<Day> days = new ArrayList<>();
        for (DailyNutritionView view : meals.dailyNutritionTotals(memberId, from, to)) {
            DailyGoal goal = goals.get(view.date());
            MacroRatio ratio =
                    versionOn(versions, view.date())
                            .map(
                                    plan ->
                                            new MacroRatio(
                                                    plan.getCarbRatio(),
                                                    plan.getProteinRatio(),
                                                    plan.getFatRatio()))
                            .orElse(null);
            days.add(
                    new Day(
                            view.date(),
                            view.mealCount(),
                            view.kcal(),
                            view.carbohydrateG(),
                            view.proteinG(),
                            view.fatG(),
                            goal == null ? null : goal.getTargetKcal(),
                            ratio,
                            goal == null ? null : goal.getAchieved()));
        }
        return days;
    }

    /** 그 날짜에 열려 있던 계획 버전. 같은 날 다시 계산해 생긴 하루짜리 버전이 여럿이면 마지막 것이다. */
    private static Optional<CoachingPlan> versionOn(List<CoachingPlan> versions, LocalDate date) {
        CoachingPlan found = null;
        for (CoachingPlan plan : versions) {
            if (plan.isOpenOn(date)) {
                found = plan;
            }
        }
        return Optional.ofNullable(found);
    }

    private WorkoutResult workout(long memberId, LocalDate weekStart) {
        return judgments
                .findAllByMemberIdAndWeekStartDateBetweenOrderByWeekStartDateAsc(
                        memberId, weekStart, weekStart)
                .stream()
                .findFirst()
                .map(WeeklyReportService::toResult)
                .orElse(null);
    }

    private static WorkoutResult toResult(WeeklyWorkoutJudgment judgment) {
        return new WorkoutResult(
                judgment.getCountedCount(), judgment.getTargetCount(), judgment.isAchieved());
    }

    private Comment comment(
            long memberId, Figures figures, int periodDays, boolean firstWeek, CoachingPlan plan) {
        if (!figures.hasRecords()) {
            return new Comment(NO_RECORD_COMMENT, CommentSource.FIXED);
        }
        try {
            String text = commentWriter.write(request(figures, periodDays, firstWeek, plan));
            return new Comment(text, CommentSource.AI);
        } catch (RuntimeException e) {
            // 실패 이유는 포트가 원인 본문 없이 담는다. 리포트는 정해 둔 문구로 저장한다(REQ-COACH-15)
            log.warn(
                    "주간 리포트 코멘트를 받지 못해 정해 둔 문구로 저장한다. memberId={}, reason={}",
                    memberId,
                    e.getMessage());
            return new Comment(FIXED_COMMENT, CommentSource.FIXED);
        }
    }

    private static WeeklyReportCommentWriter.Request request(
            Figures figures, int periodDays, boolean firstWeek, CoachingPlan plan) {
        WeeklyReportContent.Diet diet = figures.diet();
        WeeklyReportContent.Nutrients nutrients = figures.nutrients();
        WeeklyReportContent.Workout workout = figures.workout();
        WeeklyReportContent.Weight weight = figures.weight();
        return new WeeklyReportCommentWriter.Request(
                periodDays,
                firstWeek,
                plan.getCalcInput().healthGoal(),
                new WeeklyReportCommentWriter.Diet(
                        diet.loggedDays(),
                        diet.achievedDays(),
                        diet.avgIntakeKcal(),
                        diet.avgTargetKcal(),
                        diet.level()),
                new WeeklyReportCommentWriter.Nutrients(
                        nutrients.carbRate(),
                        nutrients.proteinRate(),
                        nutrients.fatRate(),
                        nutrients.weakest()),
                new WeeklyReportCommentWriter.Workout(
                        workout.countedCount(), workout.targetCount(), workout.level()),
                new WeeklyReportCommentWriter.Weight(
                        weight.firstKg(), weight.lastKg(), weight.changeKg(), weight.trend()));
    }
}

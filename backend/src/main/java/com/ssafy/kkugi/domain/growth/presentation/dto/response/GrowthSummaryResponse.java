package com.ssafy.kkugi.domain.growth.presentation.dto.response;

import com.ssafy.kkugi.domain.growth.application.GrowthBadge;
import com.ssafy.kkugi.domain.growth.application.GrowthPath;
import com.ssafy.kkugi.domain.growth.application.GrowthSummary;
import com.ssafy.kkugi.domain.growth.model.Streak;
import com.ssafy.kkugi.domain.growth.model.StreakEntry;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 내 성장 결과(REQ-GROWTH-11). 성장 기록이 없으면 {@code started}가 false이고 두 스트릭은 0이다. 닉네임과 이번 주 운동 횟수·목표는
 * Growth의 값이 아니라 넣지 않는다(플랜 S15P31E101-143 범위 밖).
 */
public record GrowthSummaryResponse(
        @Schema(
                        description = "꾸기를 받았는지. 온보딩을 마쳐 성장 기록이 있으면 true",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                boolean started,
        @Schema(
                        description = "성장 시작일(한국 시간). 꾸기를 받기 전이면 null",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED,
                        example = "2026-09-28")
                LocalDate startedOn,
        @Schema(
                        description = "식단 스트릭",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                DietStreakResponse diet,
        @Schema(
                        description = "운동 스트릭",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                WorkoutStreakResponse workout,
        @Schema(
                        description = "이 응답의 한국 시간 오늘. 한 요청에서 한 번 읽은 서버 날짜",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                LocalDate today,
        @Schema(
                        description =
                                "저장된 뱃지 정의와 본인의 획득 사실. category, threshold, code 오름차순. 조회로 지급하지 않는다",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                List<BadgeResponse> badges,
        @Schema(
                        description =
                                "성장 시작일부터 한국 시간 오늘까지 중 최근 최대 31일의 저장 판정. 성장 기록이 없으면 범위는 null이고 목록은 비어 있다",
                        nullable = false,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                PathResponse path) {

    public static GrowthSummaryResponse from(GrowthSummary summary) {
        return new GrowthSummaryResponse(
                summary.started(),
                summary.startedOn(),
                DietStreakResponse.of(summary.diet(), summary.dietThisWeek()),
                WorkoutStreakResponse.from(summary.workout()),
                summary.today(),
                summary.badges().stream().map(BadgeResponse::from).toList(),
                PathResponse.from(summary.path()));
    }

    @Schema(name = "GrowthBadgeResponse")
    public record BadgeResponse(
            @Schema(
                            description = "표시명과 독립적인 뱃지 종류 코드",
                            nullable = false,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    String code,
            @Schema(
                            description = "뱃지 표시명",
                            nullable = false,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    String name,
            @Schema(
                            description = "뱃지 설명",
                            nullable = false,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    String description,
            @Schema(
                            description = "저장된 분류 코드. 현재 DIET와 WORKOUT",
                            nullable = false,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    String category,
            @Schema(
                            description = "저장된 조건 종류 코드. 현재 STREAK_DAYS와 STREAK_WEEKS",
                            nullable = false,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    String conditionKind,
            @Schema(
                            description = "해당 조건의 기준값. 식단은 연속 달성 일수이고 운동은 연속 달성 주수다",
                            nullable = false,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    int threshold,
            @Schema(
                            description =
                                    "최초 지급하여 저장한 시각을 +09:00으로 반환한다. 미획득은 null. 조건 충족일로 소급하지 않는다",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    OffsetDateTime earnedAt) {

        static BadgeResponse from(GrowthBadge badge) {
            return new BadgeResponse(
                    badge.code(),
                    badge.name(),
                    badge.description(),
                    badge.category(),
                    badge.conditionKind(),
                    badge.threshold(),
                    badge.earnedAt());
        }
    }

    @Schema(name = "GrowthPathResponse")
    public record PathResponse(
            @Schema(
                            description = "성장 시작일과 오늘의 30일 전 중 늦은 한국 날짜. 성장 기록이 없으면 null",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    LocalDate from,
            @Schema(
                            description = "한국 시간 오늘. 성장 기록이 없으면 null",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    LocalDate to,
            @Schema(
                            description = "양 끝 포함 날짜순 저장 식단 판정. 없는 판정을 추측하지 않는다",
                            nullable = false,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    List<PathDayResponse> days,
            @Schema(
                            description = "표시 범위와 겹치는 최대 6개 주의 저장 판정. 주 시작일순",
                            nullable = false,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    List<PathWeekResponse> weeklyGoals) {

        static PathResponse from(GrowthPath path) {
            return new PathResponse(
                    path.from(),
                    path.to(),
                    path.days().stream()
                            .map(d -> new PathDayResponse(d.date(), d.dietAchieved()))
                            .toList(),
                    path.weeklyGoals().stream()
                            .map(
                                    w ->
                                            new PathWeekResponse(
                                                    w.weekStartDate(), w.achieved(), w.recovered()))
                            .toList());
        }
    }

    @Schema(name = "GrowthPathDayResponse")
    public record PathDayResponse(
            @Schema(
                            description = "한국 날짜",
                            nullable = false,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    LocalDate date,
            @Schema(
                            description = "저장 식단 판정 true/false. 판정 없음은 null이며 미달성과 다르다",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    Boolean dietAchieved) {}

    @Schema(name = "GrowthPathWeekResponse")
    public record PathWeekResponse(
            @Schema(
                            description = "해당 주의 한국 시간 월요일",
                            nullable = false,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    LocalDate weekStartDate,
            @Schema(
                            description = "성장에 반영된 저장 주간 판정. 판정 없으면 null",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    Boolean achieved,
            @Schema(
                            description = "명시적 문의 복구로 받은 달성 결과인가. 복구일을 운동 목표 도달일로 사용하지 않는다",
                            nullable = false,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    boolean recovered) {}

    /** 식단 스트릭. 하루 목표를 달성한 날이 이어진 일수다(REQ-GROWTH-06·07). */
    public record DietStreakResponse(
            @Schema(
                            description = "지금 이어지고 있는 일수",
                            nullable = false,
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "5")
                    int currentDays,
            @Schema(
                            description = "가장 길었던 일수. 보여 줄지는 화면이 정한다(Q-GROWTH-05)",
                            nullable = false,
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "5")
                    int longestDays,
            @Schema(
                            description = "가장 늦게 판정된 날짜. 판정이 하나도 없으면 null",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "2026-10-20")
                    LocalDate lastJudgedOn,
            @Schema(
                            description =
                                    "이번 주(한국 시간 월요일부터 오늘까지) 판정이 끝난 날의 결과. 날짜순. 판정이 없는 날은 넣지 않는다",
                            nullable = false,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    List<DayResultResponse> thisWeek) {

        static DietStreakResponse of(Streak streak, List<StreakEntry> thisWeek) {
            return new DietStreakResponse(
                    streak.getCurrent(),
                    streak.getLongest(),
                    streak.getLastJudgedOn(),
                    thisWeek.stream().map(DayResultResponse::from).toList());
        }
    }

    /** 하루 목표 판정 결과 하나. */
    public record DayResultResponse(
            @Schema(
                            description = "판정한 날짜(한국 시간)",
                            nullable = false,
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "2026-10-19")
                    LocalDate date,
            @Schema(
                            description = "하루 목표를 달성했는지",
                            nullable = false,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    boolean achieved) {

        static DayResultResponse from(StreakEntry entry) {
            return new DayResultResponse(entry.on(), entry.achieved());
        }
    }

    /** 운동 스트릭. 주간 운동 목표를 채운 주가 이어진 주수다(REQ-GROWTH-13). */
    public record WorkoutStreakResponse(
            @Schema(
                            description = "지금 이어지고 있는 주수",
                            nullable = false,
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "3")
                    int currentWeeks,
            @Schema(
                            description = "가장 길었던 주수. 보여 줄지는 화면이 정한다(Q-GROWTH-05)",
                            nullable = false,
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "3")
                    int longestWeeks,
            @Schema(
                            description = "가장 늦게 판정된 주의 시작 월요일. 판정이 하나도 없으면 null",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.REQUIRED,
                            example = "2026-10-12")
                    LocalDate lastWeekStartDate) {

        static WorkoutStreakResponse from(Streak streak) {
            return new WorkoutStreakResponse(
                    streak.getCurrent(), streak.getLongest(), streak.getLastJudgedOn());
        }
    }
}

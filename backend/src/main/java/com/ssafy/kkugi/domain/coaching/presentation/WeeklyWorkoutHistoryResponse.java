package com.ssafy.kkugi.domain.coaching.presentation;

import com.ssafy.kkugi.domain.coaching.application.WeeklyWorkoutHistory;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.List;

/** 목표 조회와 실패·비용을 분리한 확정 판정 이력 응답. */
public record WeeklyWorkoutHistoryResponse(
        @Schema(
                        description = "범위 시작일. 한국 시간 오늘의 30일 전. 양 끝 포함",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                LocalDate from,
        @Schema(description = "범위 종료일. 한국 시간 오늘", requiredMode = Schema.RequiredMode.REQUIRED)
                LocalDate to,
        @Schema(
                        description = "범위와 겹치는 최대 6개 주. 주 시작일 오름차순",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                List<Week> weeks) {

    public static WeeklyWorkoutHistoryResponse from(WeeklyWorkoutHistory history) {
        return new WeeklyWorkoutHistoryResponse(
                history.from(),
                history.to(),
                history.weeks().stream()
                        .map(
                                w ->
                                        new Week(
                                                w.weekStartDate(),
                                                w.achieved(),
                                                w.achievedOn(),
                                                w.targetCount()))
                        .toList());
    }

    @Schema(name = "WeeklyWorkoutGoalHistoryWeek")
    public record Week(
            @Schema(description = "해당 주의 월요일. 한국 시간", requiredMode = Schema.RequiredMode.REQUIRED)
                    LocalDate weekStartDate,
            @Schema(
                            description =
                                    "저장된 판정의 달성 여부. 판정이 없으면 null. 현재 진행의 progress.achieved와 다르다",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    Boolean achieved,
            @Schema(
                            description =
                                    "저장 목표에 인정 운동의 날짜순 누계가 처음 도달한 한국 종료 날짜. 확정 달성이 아니거나 근거가 부족하면 null. 판정 처리일·업로드일·복구일로 추측하지 않는다. 표시 범위 밖이어도 해당 주 안이면 반환한다",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    LocalDate achievedOn,
            @Schema(
                            description =
                                    "저장된 판정에 적용된 목표 횟수(1~7). 판정이 없으면 null. 지금 설정한 목표로 다시 계산하지 않는다. 판정 때 센 인정 횟수는 화면에 쓰지 않는 값이라 내보내지 않는다(S15P31E101-279)",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    Integer targetCount) {}
}

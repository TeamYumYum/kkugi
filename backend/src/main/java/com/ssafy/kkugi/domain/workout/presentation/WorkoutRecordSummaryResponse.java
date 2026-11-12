package com.ssafy.kkugi.domain.workout.presentation;

import com.ssafy.kkugi.domain.workout.application.WorkoutRecordListItem;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordData;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordSummary;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * 기록 목록 항목. 날짜·루틴 이름 또는 자유 운동·운동 시간과 수행 종목 수·새 PR 종목을 담는다(REQ-WORKOUT-28, S15P31E101-643). 세트 구성은
 * 상세에서 본다.
 */
public record WorkoutRecordSummaryResponse(
        @Schema(
                        description = "서버 세션 ID. 상세 경로의 sessionId",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                Long id,
        @Schema(
                        description = "기기가 만든 세션 UUID. 폰의 기록 사본과 대응한다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                UUID clientUuid,
        @Schema(
                        description = "시작 당시 루틴 ID. 자유 운동이면 null. 루틴이 삭제됐어도 값은 남는다",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                Long routineId,
        @Schema(
                        description = "시작 당시 루틴 이름 사본. null이면 자유 운동",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                String routineName,
        @Schema(
                        description = "일정의 당시 예정일 사본. yyyy-MM-dd. 일정 없이 시작했으면 null. 귀속일이 아니다",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                LocalDate scheduledDate,
        @Schema(description = "운동 시작 시각(+09:00)", requiredMode = Schema.RequiredMode.REQUIRED)
                OffsetDateTime startedAt,
        @Schema(
                        description = "운동 종료 시각(+09:00). 이 시각의 한국 날짜가 기록의 귀속일이다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                OffsetDateTime endedAt,
        @Schema(
                        description =
                                "수행 종목 수. 종료 당시 구성에서 완료 세트가 하나 이상인 서로 다른 종목 수다. 전부 건너뛴 종목과 시작 구성은 세지 않는다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                Integer exerciseCount,
        @Schema(
                        description =
                                "이 기록에서 새로 세운 PR을 종목마다 한 줄로 묶은 것. 종목 순번 순서다. 기준선으로 보관한 첫 기록은 PR이 아니라 넣지 않는다(Q-GROWTH-07). 없으면 빈 배열",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                List<NewRecordExerciseResponse> newRecordExercises) {

    public static WorkoutRecordSummaryResponse from(WorkoutRecordListItem item) {
        WorkoutRecordSummary summary = item.summary();
        return new WorkoutRecordSummaryResponse(
                summary.sessionId(),
                UUID.fromString(summary.clientUuid()),
                summary.routineId(),
                summary.routineNameSnapshot(),
                summary.scheduledDateSnapshot(),
                seoul(summary.startedAt()),
                seoul(summary.endedAt()),
                item.exerciseCount(),
                item.newRecordExercises().stream()
                        .map(
                                r ->
                                        new NewRecordExerciseResponse(
                                                r.exerciseId(),
                                                r.exerciseName(),
                                                r.reps(),
                                                PersonalRecordListResponse.plain(r.weightKg())))
                        .toList());
    }

    /** 한 종목에서 이 기록이 세운 PR 가운데 가장 무거운 것. 무게가 같으면 횟수가 많은 것이다(S15P31E101-643). */
    public record NewRecordExerciseResponse(
            @Schema(description = "종목 ID", requiredMode = Schema.RequiredMode.REQUIRED)
                    Long exerciseId,
            @Schema(description = "수행 당시 종목 이름", requiredMode = Schema.RequiredMode.REQUIRED)
                    String exerciseName,
            @Schema(description = "그 PR의 반복 횟수", requiredMode = Schema.RequiredMode.REQUIRED)
                    Integer reps,
            @Schema(description = "그 PR의 무게(kg)", requiredMode = Schema.RequiredMode.REQUIRED)
                    BigDecimal weightKg) {}

    /** 저장 기준인 서울 시각을 오프셋 시각으로 내보낸다(API 규약 4장). */
    static OffsetDateTime seoul(LocalDateTime value) {
        return value == null ? null : value.atZone(WorkoutRecordData.SEOUL).toOffsetDateTime();
    }
}

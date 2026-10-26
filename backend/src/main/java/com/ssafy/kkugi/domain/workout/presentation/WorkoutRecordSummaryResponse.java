package com.ssafy.kkugi.domain.workout.presentation;

import com.ssafy.kkugi.domain.workout.model.WorkoutRecordData;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordSummary;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.UUID;

/** 기록 목록 항목. 날짜·루틴 이름 또는 자유 운동·운동 시간만 담는다(REQ-WORKOUT-28). 구성은 상세에서 본다. */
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
                OffsetDateTime endedAt) {

    public static WorkoutRecordSummaryResponse from(WorkoutRecordSummary summary) {
        return new WorkoutRecordSummaryResponse(
                summary.sessionId(),
                UUID.fromString(summary.clientUuid()),
                summary.routineId(),
                summary.routineNameSnapshot(),
                summary.scheduledDateSnapshot(),
                seoul(summary.startedAt()),
                seoul(summary.endedAt()));
    }

    /** 저장 기준인 서울 시각을 오프셋 시각으로 내보낸다(API 규약 4장). */
    static OffsetDateTime seoul(LocalDateTime value) {
        return value == null ? null : value.atZone(WorkoutRecordData.SEOUL).toOffsetDateTime();
    }
}

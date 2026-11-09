package com.ssafy.kkugi.domain.workout.presentation;

import static com.ssafy.kkugi.domain.workout.presentation.WorkoutRecordSummaryResponse.seoul;

import com.ssafy.kkugi.domain.workout.model.ExerciseRecordType;
import com.ssafy.kkugi.domain.workout.model.ExerciseWeightType;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordData;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordSetStatus;
import com.ssafy.kkugi.domain.workout.model.WorkoutRecordValues;
import com.ssafy.kkugi.domain.workout.model.WorkoutSession;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * 완료 기록 하나의 전체 내용(REQ-WORKOUT-28). 시작 당시 구성과 종료 당시 구성을 나눠 보인다. 필드 이름은 업로드 요청(S15P31E101-116)과 같다.
 */
public record WorkoutRecordDetailResponse(
        @Schema(description = "서버 세션 ID", requiredMode = Schema.RequiredMode.REQUIRED) Long id,
        @Schema(description = "기기가 만든 세션 UUID", requiredMode = Schema.RequiredMode.REQUIRED)
                UUID clientUuid,
        @Schema(
                        description = "시작 당시 루틴 ID. 자유 운동이면 null",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                Long routineId,
        @Schema(
                        description = "시작 당시 루틴 이름 사본. null이면 자유 운동",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                String routineName,
        @Schema(
                        description =
                                "시작 출처 일정 ID. 일정 없이 시작했으면 null. 일정과의 실제 완료 연결은 일정의 completedSessionId가 기준이다",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                Long scheduleId,
        @Schema(
                        description = "일정의 당시 예정일 사본. yyyy-MM-dd. 귀속일이 아니다",
                        nullable = true,
                        requiredMode = Schema.RequiredMode.REQUIRED)
                LocalDate scheduledDate,
        @Schema(description = "운동 시작 시각(+09:00)", requiredMode = Schema.RequiredMode.REQUIRED)
                OffsetDateTime startedAt,
        @Schema(
                        description = "운동 종료 시각(+09:00). 이 시각의 한국 날짜가 귀속일이다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                OffsetDateTime endedAt,
        @Schema(
                        description = "시작 당시 구성. 순번 오름차순. 자유 운동이면 빈 배열일 수 있다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                List<WorkoutRecordExerciseResponse> startExercises,
        @Schema(
                        description = "종료 당시 구성(추가·건너뜀·실제값 포함). 순번 오름차순",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                List<WorkoutRecordExerciseResponse> performedExercises,
        @Schema(
                        description =
                                "총 볼륨(kg). 무게와 횟수로 기록한 종목의 완료 세트만 센 값이다. 실제 무게와 횟수의 곱을 합산한 뒤 소수 첫째 자리에서 반올림한다",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                long totalVolumeKg) {

    public static WorkoutRecordDetailResponse from(WorkoutSession session) {
        WorkoutRecordData data = session.content();
        return new WorkoutRecordDetailResponse(
                session.getId(),
                UUID.fromString(session.getClientUuid()),
                data.routineId(),
                data.routineNameSnapshot(),
                data.scheduleId(),
                data.scheduledDateSnapshot(),
                seoul(data.startedAt()),
                seoul(data.endedAt()),
                data.startComposition().stream().map(WorkoutRecordExerciseResponse::from).toList(),
                data.performedComposition().stream()
                        .map(WorkoutRecordExerciseResponse::from)
                        .toList(),
                data.totalVolumeKg());
    }

    public record WorkoutRecordExerciseResponse(
            @Schema(description = "구성 안의 종목 순번(1부터)", requiredMode = Schema.RequiredMode.REQUIRED)
                    int sortOrder,
            @Schema(
                            description = "대응하는 시작 종목 순번. 시작 구성과 운동 중 추가한 종목은 null",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    Integer originStartOrder,
            @Schema(description = "운동 종목 ID", requiredMode = Schema.RequiredMode.REQUIRED)
                    Long exerciseId,
            @Schema(description = "기록 당시 종목 이름", requiredMode = Schema.RequiredMode.REQUIRED)
                    String exerciseName,
            @Schema(description = "기록 당시 기록 방식", requiredMode = Schema.RequiredMode.REQUIRED)
                    ExerciseRecordType recordType,
            @Schema(description = "기록 당시 중량 의미", requiredMode = Schema.RequiredMode.REQUIRED)
                    ExerciseWeightType weightType,
            @Schema(description = "세트 사이 휴식(초)", requiredMode = Schema.RequiredMode.REQUIRED)
                    int restSeconds,
            @Schema(
                            description = "건너뛴 종목이면 true. 완료한 세트는 보존된다(D40)",
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    boolean skipped,
            @Schema(description = "세트. 세트 순번 오름차순", requiredMode = Schema.RequiredMode.REQUIRED)
                    List<WorkoutRecordSetResponse> sets) {

        static WorkoutRecordExerciseResponse from(WorkoutRecordData.ExerciseData e) {
            return new WorkoutRecordExerciseResponse(
                    e.sortOrder(),
                    e.originStartOrder(),
                    e.exerciseId(),
                    e.exerciseName(),
                    e.recordType(),
                    e.weightType(),
                    e.restSeconds(),
                    e.skipped(),
                    e.sets().stream().map(WorkoutRecordSetResponse::from).toList());
        }
    }

    public record WorkoutRecordSetResponse(
            @Schema(description = "종목 안의 세트 순번(1부터)", requiredMode = Schema.RequiredMode.REQUIRED)
                    int setNo,
            @Schema(
                            description = "대응하는 시작 세트 순번. 시작 구성과 추가한 세트는 null",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    Integer originStartSetNo,
            @Schema(description = "목표값", requiredMode = Schema.RequiredMode.REQUIRED)
                    WorkoutRecordValuesResponse target,
            @Schema(
                            description = "실제 수행값. COMPLETED가 아니면 null",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    WorkoutRecordValuesResponse actual,
            @Schema(description = "세트 상태", requiredMode = Schema.RequiredMode.REQUIRED)
                    WorkoutRecordSetStatus status,
            @Schema(
                            description = "세트 완료 시각(+09:00). COMPLETED가 아니면 null",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    OffsetDateTime completedAt) {

        static WorkoutRecordSetResponse from(WorkoutRecordData.SetData s) {
            return new WorkoutRecordSetResponse(
                    s.setNo(),
                    s.originStartSetNo(),
                    WorkoutRecordValuesResponse.from(s.target()),
                    WorkoutRecordValuesResponse.from(s.actual()),
                    s.status(),
                    seoul(s.completedAt()));
        }
    }

    /** 기록 방식에 필요한 값만 있고 나머지는 null이다(무게·횟수, 횟수만, 시간만). */
    public record WorkoutRecordValuesResponse(
            @Schema(
                            description = "중량(kg, 소수 둘째 자리). 무게·횟수 방식이 아니면 null",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    BigDecimal weightKg,
            @Schema(
                            description = "횟수. 시간 방식이면 null",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    Integer reps,
            @Schema(
                            description = "수행 시간(초). 시간 방식이 아니면 null",
                            nullable = true,
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    Integer durationSeconds) {

        static WorkoutRecordValuesResponse from(WorkoutRecordValues values) {
            return values == null
                    ? null
                    : new WorkoutRecordValuesResponse(
                            values.weightKg(), values.reps(), values.durationSeconds());
        }
    }
}

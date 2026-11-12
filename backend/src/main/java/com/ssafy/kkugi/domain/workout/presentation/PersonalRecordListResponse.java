package com.ssafy.kkugi.domain.workout.presentation;

import static com.ssafy.kkugi.domain.workout.presentation.WorkoutRecordSummaryResponse.seoul;

import com.ssafy.kkugi.domain.workout.application.ExercisePersonalRecords;
import com.ssafy.kkugi.domain.workout.model.CurrentPersonalRecord;
import com.ssafy.kkugi.domain.workout.model.PersonalRecord;
import io.swagger.v3.oas.annotations.media.Schema;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;

/** 종목 하나의 현재 PR(REQ-WORKOUT-31, S15P31E101-563). 종목을 감싸고 그 안에 횟수별 PR을 둔다. */
public record PersonalRecordListResponse(
        @Schema(description = "조회한 종목 ID", requiredMode = Schema.RequiredMode.REQUIRED)
                Long exerciseId,
        @Schema(description = "운동 카탈로그의 한국어 이름", requiredMode = Schema.RequiredMode.REQUIRED)
                String exerciseName,
        @Schema(
                        description = "반복 횟수 오름차순의 현재 PR. 기록이 없으면 빈 배열",
                        requiredMode = Schema.RequiredMode.REQUIRED)
                List<PersonalRecordResponse> records) {

    public static PersonalRecordListResponse from(ExercisePersonalRecords records) {
        return new PersonalRecordListResponse(
                records.exerciseId(),
                records.exerciseName(),
                records.records().stream().map(PersonalRecordResponse::from).toList());
    }

    /**
     * 무게의 꼬리 0을 떼어 업로드 응답과 같은 모양으로 맞춘다.
     *
     * <p>DB가 {@code DECIMAL(8,2)}라 110은 {@code 110.00}으로 읽힌다. 업로드 응답은 입력값을 그대로 담아 {@code 110} 이다.
     * 같은 무게가 두 응답에서 다르게 보이면 폰이 자리를 따로 다듬어야 한다. 꼬리 0을 떼면 scale이 음수가 되어 {@code 1E+2}로 직렬화될 수 있으므로 그때는
     * 0으로 되돌린다(리뷰 R2). 기록 목록의 새 PR 종목도 같은 규칙을 쓴다(S15P31E101-643).
     */
    static BigDecimal plain(BigDecimal weight) {
        BigDecimal stripped = weight.stripTrailingZeros();
        return stripped.scale() < 0 ? stripped.setScale(0) : stripped;
    }

    /** 반복 횟수 하나의 현재 PR. 그 횟수에서 가장 무거운 기록이다(Q-WORKOUT-18). */
    public record PersonalRecordResponse(
            @Schema(description = "반복 횟수", requiredMode = Schema.RequiredMode.REQUIRED)
                    Integer reps,
            @Schema(description = "그 횟수의 현재 최고 무게(kg)", requiredMode = Schema.RequiredMode.REQUIRED)
                    BigDecimal weightKg,
            @Schema(
                            description =
                                    "RECORD면 이전 최고 무게를 넘어 세운 기록이고, BASELINE이면 그 조합을 처음 들어 기준선으로"
                                            + " 보관한 기록이다. 둘 다 그 횟수의 현재 최고 무게다(Q-WORKOUT-18)",
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    PersonalRecord.Kind kind,
            @Schema(
                            description = "그 기록을 세운 세트의 완료 시각(+09:00)",
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    OffsetDateTime achievedAt,
            @Schema(
                            description =
                                    "그 기록을 세운 운동 세션 ID. 기록 상세 경로의 sessionId다. 그 세션에 삭제 표식이 있으면 상세 조회는 WORKOUT_SESSION_NOT_FOUND(404)다",
                            requiredMode = Schema.RequiredMode.REQUIRED)
                    Long sessionId) {

        static PersonalRecordResponse from(CurrentPersonalRecord record) {
            return new PersonalRecordResponse(
                    record.reps(),
                    plain(record.weightKg()),
                    record.kind(),
                    seoul(record.achievedAt()),
                    record.sessionId());
        }
    }
}

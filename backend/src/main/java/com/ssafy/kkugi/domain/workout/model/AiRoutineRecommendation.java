package com.ssafy.kkugi.domain.workout.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 회원이 받은 AI 루틴 추천 하나(REQ-WORKOUT-01, D54, S15P31E101-573). 행 수가 그 주의 사용 횟수다. 유일 키가 회원·주마다 순번 1-5를 한
 * 번씩만 허용한다. entity에도 같은 유일 키를 적어 H2 테스트가 제약을 시험한다. 설문과 AI 설명은 저장하지 않는다.
 */
@Entity
@Immutable
@Table(
        name = "ai_routine_recommendation",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_ai_routine_recommendation_member_id_week_start_date_ordinal",
                        columnNames = {"member_id", "week_start_date", "ordinal"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AiRoutineRecommendation {
    /** 한 주에 무료로 받을 수 있는 횟수(REQ-WORKOUT-01). 더 받으려면 이용권을 쓴다(ADR-0038). */
    public static final int WEEKLY_LIMIT = 5;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "member_id", nullable = false, updatable = false)
    private Long memberId;

    /** 받은 주의 월요일(한국 시간). */
    @Column(name = "week_start_date", nullable = false, updatable = false)
    private LocalDate weekStartDate;

    /** 그 주 안의 순번. 1부터 {@link #WEEKLY_LIMIT}까지는 무료이고 그 뒤는 이용권으로 받은 것이다. */
    @Column(nullable = false, updatable = false)
    private int ordinal;

    /** AI가 고른 루틴. AI 응답 순서 그대로이고 조회 조건으로 쓰지 않아 JSON 하나로 둔다(스키마 규칙 2장). */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(nullable = false, updatable = false)
    private List<StoredRoutine> routines;

    /** 참이면 결과 위에 의료진 지시를 먼저 따르라는 고정 안내를 띄운다. 다시 볼 때도 띄우려고 저장한다. */
    @Column(name = "is_medical_notice", nullable = false, updatable = false)
    private boolean medicalNotice;

    /** 한국 시간. JVM 시간대에 맡기지 않고 서비스의 시계 값을 넣는다. */
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public static AiRoutineRecommendation create(
            Long memberId,
            LocalDate weekStartDate,
            int ordinal,
            List<StoredRoutine> routines,
            boolean medicalNotice,
            LocalDateTime createdAt) {
        if (memberId == null
                || memberId <= 0
                || weekStartDate == null
                || weekStartDate.getDayOfWeek() != DayOfWeek.MONDAY
                || ordinal < 1
                || routines == null
                || routines.isEmpty()
                || createdAt == null) {
            throw new IllegalArgumentException("AI 루틴 추천 값이 올바르지 않다");
        }
        AiRoutineRecommendation recommendation = new AiRoutineRecommendation();
        recommendation.memberId = memberId;
        recommendation.weekStartDate = weekStartDate;
        recommendation.ordinal = ordinal;
        recommendation.routines = List.copyOf(routines);
        recommendation.medicalNotice = medicalNotice;
        recommendation.createdAt = createdAt;
        return recommendation;
    }

    /** 루틴 키. 저장 요청이 이 키로 루틴을 고른다. AI 응답 순서대로 1부터 붙인다. */
    public static String key(int index) {
        return "AI_" + (index + 1);
    }

    /** AI가 고른 루틴 하나. */
    public record StoredRoutine(String name, int timesPerWeek, List<StoredExercise> exercises) {}

    /**
     * AI가 고른 자리 하나. 자리 번호는 목록의 순서(1부터)다. 부위와 기록 방식은 추천 때의 운동 값이고, 저장 때 바꾼 운동과 종류를 비교하는 데 쓴다. 세트마다
     * 같은 횟수나 시간이다.
     */
    public record StoredExercise(
            Long exerciseId,
            BodyPart bodyPart,
            ExerciseRecordType recordType,
            int sets,
            Integer reps,
            Integer durationSeconds,
            int restSeconds) {}
}

package com.ssafy.kkugi.domain.workout.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

@Entity
@org.hibernate.annotations.Check(
        constraints =
                "set_no > 0 and (origin_start_set_no is null or origin_start_set_no > 0) and (target_weight_kg is null or target_weight_kg between 0 and 1000) and (weight_kg is null or weight_kg between 0 and 1000) and (target_reps is null or target_reps between 1 and 999) and (reps is null or reps between 1 and 999) and (target_duration_seconds is null or target_duration_seconds between 1 and 86400) and (duration_seconds is null or duration_seconds between 1 and 86400)")
@Table(
        name = "workout_record_set",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_workout_record_set_record_exercise_id_set_no",
                        columnNames = {"record_exercise_id", "set_no"}))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WorkoutRecordSet {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "record_exercise_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_workout_record_set_workout_record_exercise"))
    private WorkoutRecordExercise exercise;

    @Column(nullable = false)
    private int setNo;

    private Integer originStartSetNo;

    @Column(precision = 8, scale = 2)
    private BigDecimal targetWeightKg;

    private Integer targetReps;
    private Integer targetDurationSeconds;

    @Column(precision = 8, scale = 2)
    private BigDecimal weightKg;

    private Integer reps;
    private Integer durationSeconds;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private WorkoutRecordSetStatus status;

    private LocalDateTime completedAt;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    WorkoutRecordSet(WorkoutRecordExercise exercise, WorkoutRecordData.SetData data) {
        this.exercise = exercise;
        setNo = data.setNo();
        originStartSetNo = data.originStartSetNo();
        targetWeightKg = data.target().weightKg();
        targetReps = data.target().reps();
        targetDurationSeconds = data.target().durationSeconds();
        if (data.actual() != null) {
            weightKg = data.actual().weightKg();
            reps = data.actual().reps();
            durationSeconds = data.actual().durationSeconds();
        }
        status = data.status();
        completedAt = data.completedAt();
    }

    WorkoutRecordData.SetData data() {
        return new WorkoutRecordData.SetData(
                setNo,
                originStartSetNo,
                new WorkoutRecordValues(targetWeightKg, targetReps, targetDurationSeconds),
                status == WorkoutRecordSetStatus.COMPLETED
                        ? new WorkoutRecordValues(weightKg, reps, durationSeconds)
                        : null,
                status,
                completedAt);
    }
}

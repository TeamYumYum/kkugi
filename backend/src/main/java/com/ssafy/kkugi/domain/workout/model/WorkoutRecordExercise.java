package com.ssafy.kkugi.domain.workout.model;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

@Entity
@org.hibernate.annotations.Check(
        constraints =
                "sort_order > 0 and rest_seconds between 0 and 3600 and (origin_start_order is null or origin_start_order > 0)")
@Table(
        name = "workout_record_exercise",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_workout_record_exercise_record_id_composition_sort_order",
                        columnNames = {"record_id", "composition", "sort_order"}))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WorkoutRecordExercise {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "record_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_workout_record_exercise_workout_record"))
    private WorkoutRecord record;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private WorkoutRecordComposition composition;

    @Column(nullable = false)
    private int sortOrder;

    private Integer originStartOrder;

    @Column(nullable = false)
    private Long exerciseId;

    @Column(nullable = false, length = 100)
    private String exerciseName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ExerciseRecordType recordType;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private ExerciseWeightType weightType;

    @Column(nullable = false)
    private int restSeconds;

    @Column(name = "is_skipped", nullable = false)
    private boolean skipped;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @OneToMany(mappedBy = "exercise", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<WorkoutRecordSet> sets = new ArrayList<>();

    WorkoutRecordExercise(
            WorkoutRecord record,
            WorkoutRecordComposition composition,
            WorkoutRecordData.ExerciseData data) {
        this.record = record;
        this.composition = composition;
        sortOrder = data.sortOrder();
        originStartOrder = data.originStartOrder();
        exerciseId = data.exerciseId();
        exerciseName = data.exerciseName();
        recordType = data.recordType();
        weightType = data.weightType();
        restSeconds = data.restSeconds();
        skipped = data.skipped();
        data.sets().forEach(s -> sets.add(new WorkoutRecordSet(this, s)));
    }

    WorkoutRecordComposition composition() {
        return composition;
    }

    public Long id() {
        return id;
    }

    public WorkoutRecordData.ExerciseData data() {
        return new WorkoutRecordData.ExerciseData(
                sortOrder,
                originStartOrder,
                exerciseId,
                exerciseName,
                recordType,
                weightType,
                restSeconds,
                skipped,
                sets.stream().map(WorkoutRecordSet::data).toList());
    }
}

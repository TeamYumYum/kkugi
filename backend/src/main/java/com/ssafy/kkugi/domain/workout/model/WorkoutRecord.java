package com.ssafy.kkugi.domain.workout.model;

import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

@Entity
@Table(
        name = "workout_record",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_workout_record_session_id",
                        columnNames = "session_id"),
        indexes =
                @Index(
                        name = "idx_workout_record_started_at_session_id",
                        columnList = "started_at,session_id"))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WorkoutRecord {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "session_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_workout_record_workout_session"))
    private WorkoutSession session;

    private Long routineId;
    private Long scheduleId;
    private LocalDate scheduledDateSnapshot;

    @Column(length = 100)
    private String routineNameSnapshot;

    @Column(nullable = false)
    private LocalDateTime startedAt;

    @Column(nullable = false)
    private LocalDateTime endedAt;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @OneToMany(mappedBy = "record", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<WorkoutRecordExercise> exercises = new ArrayList<>();

    WorkoutRecord(WorkoutSession session, WorkoutRecordData data) {
        this.session = session;
        routineId = data.routineId();
        scheduleId = data.scheduleId();
        scheduledDateSnapshot = data.scheduledDateSnapshot();
        routineNameSnapshot = data.routineNameSnapshot();
        startedAt = data.startedAt();
        endedAt = data.endedAt();
        data.startComposition()
                .forEach(
                        e ->
                                exercises.add(
                                        new WorkoutRecordExercise(
                                                this, WorkoutRecordComposition.START, e)));
        data.performedComposition()
                .forEach(
                        e ->
                                exercises.add(
                                        new WorkoutRecordExercise(
                                                this, WorkoutRecordComposition.PERFORMED, e)));
    }

    WorkoutRecordData data() {
        return new WorkoutRecordData(
                routineId,
                scheduleId,
                scheduledDateSnapshot,
                routineNameSnapshot,
                startedAt,
                endedAt,
                composition(WorkoutRecordComposition.START),
                composition(WorkoutRecordComposition.PERFORMED));
    }

    private List<WorkoutRecordData.ExerciseData> composition(WorkoutRecordComposition composition) {
        return exercises.stream()
                .filter(e -> e.composition() == composition)
                .map(WorkoutRecordExercise::data)
                .toList();
    }
}

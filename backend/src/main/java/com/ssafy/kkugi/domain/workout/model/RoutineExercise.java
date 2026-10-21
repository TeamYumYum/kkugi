package com.ssafy.kkugi.domain.workout.model;

import jakarta.persistence.AttributeOverride;
import jakarta.persistence.AttributeOverrides;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/** 루틴 안의 종목 한 항목. 같은 exerciseId도 각각 다른 목표와 휴식을 가진다. */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class RoutineExercise {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Getter(AccessLevel.NONE)
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "routine_id", nullable = false)
    private Routine routine;

    @Column(nullable = false)
    private Long exerciseId;

    @Column(nullable = false)
    private int sortOrder;

    @Column(nullable = false)
    private int restSeconds;

    @Embedded
    @AttributeOverrides({
        @AttributeOverride(
                name = "recordType",
                column = @Column(name = "record_type", nullable = false, length = 30)),
        @AttributeOverride(
                name = "weightType",
                column = @Column(name = "weight_type", nullable = false, length = 30))
    })
    private ExerciseRecordingPolicy recordingPolicy;

    @Getter(AccessLevel.NONE)
    @OneToMany(mappedBy = "routineExercise", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("setNo ASC")
    private List<RoutineSetTarget> targets = new ArrayList<>();

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private LocalDateTime updatedAt;

    RoutineExercise(Routine parent, Long exerciseId, ExerciseRecordingPolicy policy) {
        this.routine = parent;
        this.exerciseId = exerciseId;
        this.recordingPolicy = policy;
    }

    void change(int order, int rest, List<RoutineSetGoal> goals) {
        this.sortOrder = order;
        this.restSeconds = rest;
        targets.clear();
        for (RoutineSetGoal goal : goals) {
            appendTarget(goal);
        }
    }

    void appendTarget(RoutineSetGoal goal) {
        targets.add(new RoutineSetTarget(this, targets.size() + 1, goal));
    }

    public List<RoutineSetTarget> getTargets() {
        return List.copyOf(targets);
    }
}

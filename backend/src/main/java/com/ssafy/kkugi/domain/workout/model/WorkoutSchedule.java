package com.ssafy.kkugi.domain.workout.model;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import jakarta.persistence.*;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Check;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Table(
        name = "routine_schedule",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_routine_schedule_completed_session_id",
                        columnNames = "completed_session_id"),
        indexes = {
            @Index(
                    name = "idx_routine_schedule_member_id_scheduled_date_id",
                    columnList = "member_id,scheduled_date,id"),
            @Index(name = "idx_routine_schedule_routine_id_id", columnList = "routine_id,id")
        })
@Check(
        name = "ck_routine_schedule_reference",
        constraints = "routine_id is not null or completed_session_id is not null")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WorkoutSchedule {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private Long memberId;

    private Long routineId;

    @Column(nullable = false)
    private LocalDate scheduledDate;

    private Long completedSessionId;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private LocalDateTime updatedAt;

    public static WorkoutSchedule create(
            Long memberId, Long routineId, LocalDate date, LocalDate today) {
        if (memberId == null
                || memberId <= 0
                || routineId == null
                || routineId <= 0
                || today == null) {
            throw invalid();
        }
        validateDate(date);
        if (date.isBefore(today)) {
            throw invalid();
        }
        var schedule = new WorkoutSchedule();
        schedule.memberId = memberId;
        schedule.routineId = routineId;
        schedule.scheduledDate = date;
        return schedule;
    }

    public void moveTo(LocalDate date) {
        ensureNotCompleted();
        validateDate(date);
        scheduledDate = date;
    }

    public void ensureNotCompleted() {
        if (completedSessionId != null) {
            throw new BusinessException(ErrorCode.WORKOUT_SCHEDULE_ALREADY_COMPLETED);
        }
    }

    public void completeWith(Long sessionId) {
        ensureNotCompleted();
        if (sessionId == null || sessionId <= 0) {
            throw invalid();
        }
        completedSessionId = sessionId;
    }

    public void detachRoutine() {
        if (completedSessionId == null) {
            throw invalid();
        }
        routineId = null;
    }

    private static void validateDate(LocalDate date) {
        if (date == null || date.getYear() < 1000 || date.getYear() > 9999) {
            throw invalid();
        }
    }

    private static BusinessException invalid() {
        return new BusinessException(ErrorCode.WORKOUT_SCHEDULE_INVALID);
    }
}

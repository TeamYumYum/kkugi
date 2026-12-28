package com.ssafy.kkugi.domain.workout.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

/**
 * Workout 회원별 저장 잠금 행(ERD 4장 {@code workout_member_lock}). 회원당 하나이고 업무 상태를 담지 않는다.
 *
 * <p>운동 기록을 저장할 때 아직 없는 UUID나 개인 기록 조합은 잠글 행이 없다. 없는 행을 {@code for update}로 찾으면 InnoDB는 빈 구간을 잠그고,
 * 같은 구간을 잠근 두 저장이 서로의 INSERT를 막아 데드락이 난다. 그래서 항상 있는 이 행을 먼저 잠근다.
 */
@Entity
@Table(
        name = "workout_member_lock",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_workout_member_lock_member_id",
                        columnNames = {"member_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WorkoutMemberLock {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Member ID 참조. 다른 컨텍스트라 객체로 들지 않는다. */
    @Column(name = "member_id", nullable = false)
    private Long memberId;

    /** 만든 시각. 값이 바뀌지 않으므로 {@code updated_at}을 두지 않는다(스키마 규칙 3장). */
    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public static WorkoutMemberLock forMember(Long memberId) {
        WorkoutMemberLock lock = new WorkoutMemberLock();
        lock.memberId = memberId;
        return lock;
    }
}

package com.ssafy.kkugi.domain.workout.model;

import static com.ssafy.kkugi.domain.workout.model.WorkoutRecordValues.require;

import jakarta.persistence.*;
import java.time.LocalDateTime;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.UpdateTimestamp;

@Entity
@Table(
        name = "workout_session",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_workout_session_client_uuid",
                        columnNames = "client_uuid"),
        indexes =
                @Index(
                        name = "idx_workout_session_member_id_deleted_at",
                        columnList = "member_id,deleted_at"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class WorkoutSession {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 36, updatable = false)
    private String clientUuid;

    @Column(nullable = false, updatable = false)
    private Long memberId;

    /**
     * 서버에 처음 저장한 시각(한국 시간). 같은 UUID 재전송으로 바뀌지 않는다. 주간 운동 판정이 "그 주 안에 저장했는가"를 이 값으로 본다(정책 1장 8). JVM
     * 시간대에 맡기지 않고 {@link #complete}가 받은 한국 시간 시계 값을 넣는다(S15P31E101-259 D1).
     */
    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private LocalDateTime updatedAt;

    private LocalDateTime deletedAt;

    @OneToOne(
            mappedBy = "session",
            cascade = CascadeType.ALL,
            orphanRemoval = true,
            fetch = FetchType.LAZY)
    @Getter(AccessLevel.NONE)
    private WorkoutRecord record;

    public static WorkoutSession complete(
            long memberId, UUID clientUuid, WorkoutRecordData data, LocalDateTime now) {
        require(memberId > 0 && clientUuid != null && data != null, "회원·UUID·완료 내용이 필요하다");
        data.validateCompletion(now);
        var session = new WorkoutSession();
        session.memberId = memberId;
        session.clientUuid = clientUuid.toString();
        session.createdAt = now;
        session.record = new WorkoutRecord(session, data);
        return session;
    }

    public boolean isOwnedBy(long memberId) {
        return this.memberId == memberId;
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    public WorkoutRecordData content() {
        return record == null ? null : record.data();
    }

    public void delete(LocalDateTime now) {
        require(now != null, "삭제 시각이 필요하다");
        if (!isDeleted()) {
            deletedAt = now;
            record = null;
        }
    }
}

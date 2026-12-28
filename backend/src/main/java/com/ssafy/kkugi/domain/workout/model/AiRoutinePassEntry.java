package com.ssafy.kkugi.domain.workout.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

/** 이용권이 늘거나 준 이력 한 줄(ADR-0038). 추가만 한다. 유일 키가 같은 근거의 같은 변화를 한 번만 허용한다. */
@Entity
@Immutable
@Table(
        name = "ai_routine_pass_entry",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_ai_routine_pass_entry_entry_type_source_id",
                        columnNames = {"entry_type", "source_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AiRoutinePassEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "member_id", nullable = false, updatable = false)
    private Long memberId;

    @Enumerated(EnumType.STRING)
    @Column(name = "entry_type", nullable = false, updatable = false, length = 30)
    private AiRoutinePassEntryType type;

    /** 근거의 ID. 뜻은 {@link AiRoutinePassEntryType}에 있다. */
    @Column(name = "source_id", nullable = false, updatable = false)
    private Long sourceId;

    /** 바뀐 장수. 늘 양수이고 방향은 종류가 정한다. */
    @Column(nullable = false, updatable = false)
    private int quantity;

    /** 한국 시간. 서비스의 시계 값을 넣는다. */
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public static AiRoutinePassEntry of(
            Long memberId,
            AiRoutinePassEntryType type,
            Long sourceId,
            int quantity,
            LocalDateTime createdAt) {
        if (memberId == null
                || type == null
                || sourceId == null
                || quantity <= 0
                || createdAt == null) {
            throw new IllegalArgumentException("이용권 이력 값이 올바르지 않다");
        }
        AiRoutinePassEntry entry = new AiRoutinePassEntry();
        entry.memberId = memberId;
        entry.type = type;
        entry.sourceId = sourceId;
        entry.quantity = quantity;
        entry.createdAt = createdAt;
        return entry;
    }
}

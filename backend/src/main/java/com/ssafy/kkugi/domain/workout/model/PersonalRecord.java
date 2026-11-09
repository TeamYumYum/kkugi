package com.ssafy.kkugi.domain.workout.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.Immutable;

/** 기준선과 PR 이력은 추가만 허용한다. 쓰기는 저장소의 중복 처리 경로를 사용한다. */
@Entity
@Immutable
@Table(
        name = "personal_record",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_personal_record_member_id_exercise_id_reps_weight_kg",
                        columnNames = {"member_id", "exercise_id", "reps", "weight_kg"}))
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PersonalRecord {
    public enum Kind {
        BASELINE,
        RECORD
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, updatable = false)
    private Long memberId;

    @Column(nullable = false, updatable = false)
    private Long exerciseId;

    @Column(nullable = false, updatable = false)
    private int reps;

    @Column(nullable = false, precision = 8, scale = 2, updatable = false)
    private BigDecimal weightKg;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30, updatable = false)
    private Kind kind;

    @Column(nullable = false, updatable = false)
    private Long sessionId;

    @Column(nullable = false, updatable = false)
    private LocalDateTime achievedAt;

    @Column(nullable = false, updatable = false)
    private LocalDateTime createdAt;
}

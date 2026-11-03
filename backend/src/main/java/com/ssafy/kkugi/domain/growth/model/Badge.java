package com.ssafy.kkugi.domain.growth.model;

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
import org.hibernate.annotations.UpdateTimestamp;

/** Flyway가 관리하는 뱃지 정의. code는 표시명과 독립적인 종류 식별자다. */
@Entity
@Table(
        name = "badge",
        uniqueConstraints = @UniqueConstraint(name = "uk_badge_code", columnNames = "code"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Badge {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 30, updatable = false)
    private String code;

    @Column(nullable = false, length = 50)
    private String name;

    @Column(nullable = false, length = 255)
    private String description;

    @Column(nullable = false, length = 30)
    private String category;

    @Column(name = "condition_kind", nullable = false, length = 30)
    private String conditionKind;

    @Column(nullable = false)
    private int threshold;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    /** 이 정의가 그 묶음의 스트릭 마일스톤이고, 최장 스트릭이 문턱에 닿았는지 본다(모델 문서 8.3절 B3·B7). */
    public boolean qualifiesStreak(BadgeStreakKind kind, int longest) {
        return kind != null
                && kind.getCategory().equals(category)
                && kind.getConditionKind().equals(conditionKind)
                && threshold > 0
                && longest >= threshold;
    }
}

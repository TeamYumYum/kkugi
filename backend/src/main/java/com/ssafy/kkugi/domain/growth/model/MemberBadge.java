package com.ssafy.kkugi.domain.growth.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

/** 회원의 최초 획득 사실. 지급 뒤 시각과 근거를 바꾸는 명령은 두지 않는다. */
@Entity
@Table(
        name = "member_badge",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_member_badge_member_id_badge_id",
                        columnNames = {"member_id", "badge_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MemberBadge {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "member_id", nullable = false, updatable = false)
    private Long memberId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "badge_id",
            nullable = false,
            updatable = false,
            foreignKey = @ForeignKey(name = "fk_member_badge_badge"))
    private Badge badge;

    @Column(name = "earned_at", nullable = false, updatable = false)
    private LocalDateTime earnedAt;

    @Column(name = "evidence_streak_days", nullable = false, updatable = false)
    private int evidenceStreakDays;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    public static MemberBadge awardDiet(
            Long memberId, Badge badge, int longestDays, LocalDateTime earnedAt) {
        if (memberId == null
                || memberId <= 0
                || badge == null
                || earnedAt == null
                || !badge.qualifiesDietStreak(longestDays)) {
            throw new IllegalArgumentException("Invalid diet milestone evidence");
        }
        MemberBadge earned = new MemberBadge();
        earned.memberId = memberId;
        earned.badge = badge;
        earned.earnedAt = earnedAt;
        earned.evidenceStreakDays = longestDays;
        return earned;
    }
}

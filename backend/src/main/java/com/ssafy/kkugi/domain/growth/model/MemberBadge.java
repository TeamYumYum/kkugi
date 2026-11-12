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

    /** 최초 지급 당시의 최장 스트릭. 식단은 일 수이고 운동은 주 수다. 그래서 칸 이름에 단위를 넣지 않는다. */
    @Column(name = "evidence_streak_count", nullable = false, updatable = false)
    private int evidenceStreakCount;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    /** 첫 기록·PR·누적 성과는 스트릭 달성과 무관하므로 스트릭 근거를 0으로 남긴다. */
    public static MemberBadge award(Long memberId, Badge badge, LocalDateTime earnedAt) {
        if (memberId == null
                || memberId <= 0
                || badge == null
                || earnedAt == null
                || !(isFirstRecord(badge) || isPersonalRecord(badge) || isCumulative(badge))) {
            throw new IllegalArgumentException("Invalid badge evidence");
        }
        MemberBadge earned = new MemberBadge();
        earned.memberId = memberId;
        earned.badge = badge;
        earned.earnedAt = earnedAt;
        earned.evidenceStreakCount = 0;
        return earned;
    }

    private static boolean isFirstRecord(Badge badge) {
        return "FIRST_RECORD".equals(badge.getConditionKind())
                && badge.getThreshold() == 1
                && ("DIET".equals(badge.getCategory()) || "WORKOUT".equals(badge.getCategory()));
    }

    private static boolean isPersonalRecord(Badge badge) {
        return "PR_COUNT".equals(badge.getConditionKind())
                && "WORKOUT".equals(badge.getCategory())
                && badge.getThreshold() > 0;
    }

    private static boolean isCumulative(Badge badge) {
        return badge.getThreshold() > 0
                && (("VOLUME_KG".equals(badge.getConditionKind())
                                && "WORKOUT".equals(badge.getCategory()))
                        || ("PROTEIN_G".equals(badge.getConditionKind())
                                && "DIET".equals(badge.getCategory())));
    }

    /**
     * 스트릭 마일스톤 하나를 지급한다. 정의의 묶음과 조건 종류가 근거의 묶음과 맞고 최장 스트릭이 문턱에 닿아야 한다(모델 문서 8.4절). 식단 근거로 운동 뱃지를 주는
     * 조합은 여기에서 막는다(B7).
     *
     * @param longest 식단이면 최장 일 수, 운동이면 최장 주 수
     */
    public static MemberBadge awardStreak(
            Long memberId, Badge badge, BadgeStreakKind kind, int longest, LocalDateTime earnedAt) {
        if (memberId == null
                || memberId <= 0
                || badge == null
                || earnedAt == null
                || !badge.qualifiesStreak(kind, longest)) {
            throw new IllegalArgumentException("Invalid streak milestone evidence");
        }
        MemberBadge earned = new MemberBadge();
        earned.memberId = memberId;
        earned.badge = badge;
        earned.earnedAt = earnedAt;
        earned.evidenceStreakCount = longest;
        return earned;
    }
}

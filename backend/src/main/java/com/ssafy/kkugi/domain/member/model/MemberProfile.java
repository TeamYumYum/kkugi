package com.ssafy.kkugi.domain.member.model;

import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/**
 * 회원 프로필(ERD 2장 {@code member_profile}). 회원 애그리거트 안의 요소라 {@link Member}를 거쳐서만 만들고 고친다(모델 문서 2.2).
 * 키는 회원 ID이고, 같은 도메인이라 외래 키를 선언한다(스키마 규칙 5장).
 */
@Entity
@Table(name = "member_profile")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MemberProfile {

    @Id
    @Column(name = "member_id")
    private Long memberId;

    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "member_id", foreignKey = @ForeignKey(name = "fk_member_profile_member"))
    private Member member;

    @Embedded private BodyInfo bodyInfo;

    @Enumerated(EnumType.STRING)
    @Column(name = "health_goal", nullable = false, length = 30)
    private HealthGoal healthGoal;

    @Enumerated(EnumType.STRING)
    @Column(name = "avatar", nullable = false, length = 30)
    private ProfileAvatar avatar;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    static MemberProfile create(Member member, BodyInfo bodyInfo, HealthGoal healthGoal) {
        MemberProfile profile = new MemberProfile();
        profile.member = member;
        profile.bodyInfo = bodyInfo;
        profile.healthGoal = healthGoal;
        profile.avatar = ProfileAvatar.FRONT;
        return profile;
    }

    /** 값을 바꾸고, 건강 목표나 신체 정보가 실제로 바뀌었는지 돌려준다(Q-MEMBER-08). */
    boolean update(BodyInfo bodyInfo, HealthGoal healthGoal) {
        boolean changed = !this.bodyInfo.equals(bodyInfo) || this.healthGoal != healthGoal;
        this.bodyInfo = bodyInfo;
        this.healthGoal = healthGoal;
        return changed;
    }

    void changeAvatar(ProfileAvatar avatar) {
        this.avatar = avatar;
    }
}

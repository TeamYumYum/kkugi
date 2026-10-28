package com.ssafy.kkugi.domain.member.model;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import com.ssafy.kkugi.global.security.MemberRole;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/**
 * 회원 애그리거트의 루트(ERD 2장 {@code member}, 모델 문서 2.2). 소셜 계정과 프로필을 소유하고 함께 저장한다. 소셜 계정으로 처음 로그인할 때
 * 만들어지고, 온보딩을 마치면 닉네임·프로필이 채워지고 {@code onboardedAt}이 남는다. 규칙은 이 객체가 지킨다(ADR-0016).
 */
@Entity
@Table(name = "member")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Member {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** 온보딩 전에는 없다. */
    @Embedded private Nickname nickname;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 30)
    private MemberStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 30)
    private MemberRole role;

    @Column(name = "onboarded_at")
    private LocalDateTime onboardedAt;

    @Column(name = "deactivated_at")
    private LocalDateTime deactivatedAt;

    /** 공통 컬럼(스키마 규칙 3장). 저장·갱신 시 Hibernate가 채운다. */
    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    /** 가입할 때 하나만 생기고 탈퇴하면 지워진다(모델 문서 1.1). 외래 키를 가진 쪽은 {@link SocialAccount}다. */
    @Getter(AccessLevel.NONE)
    @OneToMany(mappedBy = "member", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<SocialAccount> socialAccounts = new ArrayList<>();

    /**
     * 온보딩 전과 탈퇴 뒤에는 없다. 외래 키가 반대쪽에 있어 바이트코드 향상 없이는 지연 로딩이 되지 않으므로 회원을 읽을 때 함께 읽는다. 로그인 흐름이 트랜잭션 밖에서
     * 회원을 다뤄도 지연 로딩 예외가 나지 않는다.
     */
    @OneToOne(mappedBy = "member", cascade = CascadeType.ALL, orphanRemoval = true)
    private MemberProfile profile;

    /**
     * 첫 로그인으로 가입한 회원. 활성 상태의 일반 회원이며 아직 온보딩 전이다(REQ-MEMBER-01). 소셜 계정은 회원과 함께 저장된다.
     *
     * @param email provider가 주면 저장한다. 없으면 null
     */
    public static Member register(SocialProvider provider, String providerUserId, String email) {
        Member member = new Member();
        member.status = MemberStatus.ACTIVE;
        member.role = MemberRole.USER;
        member.socialAccounts.add(SocialAccount.link(member, provider, providerUserId, email));
        return member;
    }

    /** 온보딩을 마쳤는가. 홈과 온보딩 화면을 가르는 기준이다(REQ-MEMBER-07). 탈퇴한 회원은 거짓이다. */
    public boolean isOnboarded() {
        return onboardedAt != null;
    }

    /** 소셜 계정 수. 같은 패키지의 테스트가 탈퇴로 지워졌는지 확인한다. */
    int socialAccountCount() {
        return socialAccounts.size();
    }

    /** 탈퇴했는가(REQ-MEMBER-10). */
    public boolean isWithdrawn() {
        return status == MemberStatus.DEACTIVATED;
    }

    /**
     * 탈퇴한다(REQ-MEMBER-10, Q-NF-04). 닉네임과 온보딩 시각을 비우고 프로필과 소셜 계정을 지워, 회원 행에는 ID·상태·역할·시각만 남는다. 소셜
     * 계정이 지워지므로 같은 소셜 계정으로 다시 로그인하면 새 회원이 된다(Q-MEMBER-09). 온보딩 전 회원도 탈퇴할 수 있다.
     *
     * @param withdrawnAt 호출자가 정한 지금
     * @return 이번 호출로 탈퇴했는가. 이미 탈퇴했으면 아무것도 바꾸지 않고 거짓이다
     */
    public boolean withdraw(LocalDateTime withdrawnAt) {
        if (isWithdrawn()) {
            return false;
        }
        if (withdrawnAt == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "탈퇴 시각이 필요하다");
        }
        this.status = MemberStatus.DEACTIVATED;
        this.deactivatedAt = withdrawnAt;
        this.nickname = null;
        this.onboardedAt = null;
        this.profile = null;
        this.socialAccounts.clear();
        return true;
    }

    /**
     * 온보딩을 마친다(REQ-MEMBER-05·06). 닉네임과 프로필을 채우고 시각을 남긴다. 한 번만 할 수 있고, 이미 마쳤으면 {@link
     * ErrorCode#MEMBER_ALREADY_ONBOARDED}이며 프로필은 그대로다. 탈퇴한 회원은 {@link
     * ErrorCode#MEMBER_WITHDRAWN}이다.
     *
     * @param onboardedAt 호출자가 정한 지금
     */
    public void completeOnboarding(
            Nickname nickname,
            BodyInfo bodyInfo,
            HealthGoal healthGoal,
            LocalDateTime onboardedAt) {
        if (isWithdrawn()) {
            throw new BusinessException(ErrorCode.MEMBER_WITHDRAWN);
        }
        if (isOnboarded()) {
            throw new BusinessException(ErrorCode.MEMBER_ALREADY_ONBOARDED);
        }
        requireProfileValues(nickname, bodyInfo, healthGoal);
        // 시각이 없으면 프로필만 생기고 온보딩 전으로 남아 다시 온보딩할 수 없게 된다
        if (onboardedAt == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "온보딩 시각이 필요하다");
        }
        this.nickname = nickname;
        this.profile = MemberProfile.create(this, bodyInfo, healthGoal);
        this.onboardedAt = onboardedAt;
    }

    /**
     * 프로필을 고친다(REQ-MEMBER-08). 온보딩 전이면 {@link ErrorCode#MEMBER_NOT_ONBOARDED}.
     *
     * @return 건강 목표나 신체 정보가 실제로 바뀌었는가. 닉네임만 바뀌었거나 같은 값이면 거짓이다(Q-MEMBER-08)
     */
    public boolean updateProfile(Nickname nickname, BodyInfo bodyInfo, HealthGoal healthGoal) {
        if (!isOnboarded()) {
            throw new BusinessException(ErrorCode.MEMBER_NOT_ONBOARDED);
        }
        requireProfileValues(nickname, bodyInfo, healthGoal);
        this.nickname = nickname;
        return profile.update(bodyInfo, healthGoal);
    }

    /**
     * 프로필 그림을 바꾼다(REQ-MEMBER-08, Q-MEMBER-14). 신체 정보·건강 목표와 관계가 없어 바뀐 사실을 알리지 않는다. 온보딩 전이면 {@link
     * ErrorCode#MEMBER_NOT_ONBOARDED}.
     */
    public void changeAvatar(ProfileAvatar avatar) {
        if (!isOnboarded()) {
            throw new BusinessException(ErrorCode.MEMBER_NOT_ONBOARDED);
        }
        if (avatar == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "프로필 그림이 필요하다");
        }
        profile.changeAvatar(avatar);
    }

    private static void requireProfileValues(
            Nickname nickname, BodyInfo bodyInfo, HealthGoal healthGoal) {
        if (nickname == null || bodyInfo == null || healthGoal == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "닉네임, 신체 정보, 건강 목표가 모두 필요하다");
        }
    }
}

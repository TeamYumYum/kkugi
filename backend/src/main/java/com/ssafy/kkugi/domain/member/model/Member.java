package com.ssafy.kkugi.domain.member.model;

import com.ssafy.kkugi.global.security.MemberRole;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/**
 * 회원(ERD 2장 {@code member}). 소셜 계정으로 처음 로그인할 때 만들어지고, 온보딩을 마치면 {@code onboardedAt}이 채워진다. 닉네임·프로필은
 * 온보딩(S15P31E101-33)에서 들어온다. 규칙은 이 객체가 지킨다(ADR-0016).
 */
@Entity
@Table(name = "member")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Member {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "nickname", length = 50)
    private String nickname;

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

    /** 첫 로그인으로 가입한 회원. 활성 상태의 일반 회원이며 아직 온보딩 전이다(REQ-MEMBER-01). */
    public static Member register() {
        Member member = new Member();
        member.status = MemberStatus.ACTIVE;
        member.role = MemberRole.USER;
        return member;
    }

    /** 온보딩을 마쳤는가. 홈과 온보딩 화면을 가르는 기준이다(REQ-MEMBER-07). */
    public boolean isOnboarded() {
        return onboardedAt != null;
    }
}

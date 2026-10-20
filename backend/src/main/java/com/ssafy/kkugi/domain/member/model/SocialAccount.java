package com.ssafy.kkugi.domain.member.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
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

/**
 * 소셜 계정(ERD 2장 {@code social_account}). {@code (provider, provider_user_id)}가 유일하므로 같은 소셜 계정으로는 회원이
 * 하나만 만들어진다(REQ-MEMBER-01). 회원 애그리거트 안의 요소라 {@link Member}가 가입할 때 함께 만들고 저장한다(모델 문서 2.2). 회원과 같은
 * 도메인이라 외래 키를 선언한다(스키마 규칙 5장).
 */
@Entity
@Table(
        name = "social_account",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_social_account_provider_provider_user_id",
                        columnNames = {"provider", "provider_user_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SocialAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(
            name = "member_id",
            nullable = false,
            foreignKey = @ForeignKey(name = "fk_social_account_member"))
    private Member member;

    @Enumerated(EnumType.STRING)
    @Column(name = "provider", nullable = false, length = 30)
    private SocialProvider provider;

    @Column(name = "provider_user_id", nullable = false, length = 255)
    private String providerUserId;

    @Column(name = "email", length = 255)
    private String email;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    static SocialAccount link(
            Member member, SocialProvider provider, String providerUserId, String email) {
        SocialAccount account = new SocialAccount();
        account.member = member;
        account.provider = provider;
        account.providerUserId = providerUserId;
        account.email = email;
        return account;
    }
}

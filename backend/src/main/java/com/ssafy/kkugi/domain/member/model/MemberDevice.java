package com.ssafy.kkugi.domain.member.model;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

/**
 * 알림을 받을 기기(ERD 2장 {@code member_device}, 모델 문서 2.2, REQ-MEMBER-12). 폰 하나에 기기 하나이고 그 주인은 마지막으로 등록한
 * 회원이다(Q-MEMBER-15). 회원 묶음과 나눈 애그리거트라 회원은 ID로만 가리킨다. 설치 ID는 Firebase 설치 ID다.
 */
@Entity
@Table(
        name = "member_device",
        uniqueConstraints = {
            @UniqueConstraint(
                    name = "uk_member_device_install_id",
                    columnNames = {"install_id"}),
            @UniqueConstraint(
                    name = "uk_member_device_fcm_token",
                    columnNames = {"fcm_token"})
        },
        indexes = @Index(name = "idx_member_device_member_id", columnList = "member_id"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MemberDevice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "member_id", nullable = false)
    private Long memberId;

    @Column(name = "install_id", nullable = false, length = 64, updatable = false)
    private String installId;

    @Column(name = "fcm_token", nullable = false, length = 512)
    private String fcmToken;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public static MemberDevice register(Long memberId, String installId, String fcmToken) {
        if (installId == null || installId.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "설치 ID가 비어 있다");
        }
        MemberDevice device = new MemberDevice();
        device.installId = installId;
        device.reassign(memberId, fcmToken);
        return device;
    }

    /** 같은 폰의 새 등록이다. 다른 회원이 등록하면 주인이 그 회원으로 바뀐다. */
    public void reassign(Long memberId, String fcmToken) {
        if (memberId == null) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "회원 ID가 비어 있다");
        }
        if (fcmToken == null || fcmToken.isBlank()) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "FCM 토큰이 비어 있다");
        }
        this.memberId = memberId;
        this.fcmToken = fcmToken;
    }
}

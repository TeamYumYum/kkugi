package com.ssafy.kkugi.domain.member.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import java.time.LocalDateTime;
import java.util.Map;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.DynamicUpdate;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.annotations.UpdateTimestamp;
import org.hibernate.type.SqlTypes;

/**
 * 회원에게 보낸 알림 한 건(ERD {@code member_notification}, 모델 문서 2.2 받은 알림, S15P31E101-603). 알림 키가 같으면 한
 * 행이고, 다시 보내면 내용과 보낸 시각을 덮어쓰고 안 읽음으로 돌린다. 폰이 같은 키의 알림을 덮어쓰는 규칙과 같다. 회원은 ID로만 가리킨다.
 *
 * <p>바뀐 칸만 갱신한다. 읽음 처리가 읽은 시점의 제목·본문·보낸 시각을 다시 써서, 그 사이에 다시 보낸 알림을 옛 내용으로 되돌리지 않게 하기 위해서다(리뷰 R1
 * F2).
 */
@Entity
@DynamicUpdate
@Table(
        name = "member_notification",
        uniqueConstraints =
                @UniqueConstraint(
                        name = "uk_member_notification_member_id_notification_key",
                        columnNames = {"member_id", "notification_key"}),
        indexes =
                @Index(
                        name = "idx_member_notification_member_id_sent_at",
                        columnList = "member_id, sent_at"))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MemberNotification {

    static final int KEY_MAX = 100;
    static final int TYPE_MAX = 30;
    static final int TITLE_MAX = 100;
    static final int BODY_MAX = 500;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "member_id", nullable = false, updatable = false)
    private Long memberId;

    @Column(name = "notification_key", nullable = false, length = KEY_MAX, updatable = false)
    private String notificationKey;

    /** 알림 키의 {@code :} 앞부분. 예: {@code LAST_MEAL}, {@code WEEKLY_REPORT} */
    @Column(name = "type", nullable = false, length = TYPE_MAX, updatable = false)
    private String type;

    @Column(name = "title", nullable = false, length = TITLE_MAX)
    private String title;

    @Column(name = "body", nullable = false, length = BODY_MAX)
    private String body;

    /** 폰이 화면을 열 때 쓰는 추가 데이터. 조회 조건으로 쓰지 않는다(스키마 규칙 2장). */
    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "data", nullable = false)
    private Map<String, String> data;

    @Column(name = "sent_at", nullable = false)
    private LocalDateTime sentAt;

    @Column(name = "read_at")
    private LocalDateTime readAt;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;

    public static MemberNotification sent(
            Long memberId,
            String notificationKey,
            String title,
            String body,
            Map<String, String> data,
            LocalDateTime sentAt) {
        if (memberId == null) {
            throw new IllegalArgumentException("회원 ID가 비어 있다");
        }
        String key = requireText(notificationKey, "알림 키", KEY_MAX);
        MemberNotification notification = new MemberNotification();
        notification.memberId = memberId;
        notification.notificationKey = key;
        notification.type = typeOf(key);
        notification.resend(title, body, data, sentAt);
        return notification;
    }

    /** 알림 키의 {@code :} 앞부분을 종류로 쓴다. {@code :}이 없으면 키 전체다. */
    public static String typeOf(String notificationKey) {
        int colon = notificationKey.indexOf(':');
        String type = colon < 0 ? notificationKey : notificationKey.substring(0, colon);
        return requireText(type, "알림 종류", TYPE_MAX);
    }

    /** 같은 키의 알림을 다시 보냈다. 내용과 시각을 바꾸고 안 읽음으로 돌린다. */
    public void resend(String title, String body, Map<String, String> data, LocalDateTime sentAt) {
        if (sentAt == null) {
            throw new IllegalArgumentException("보낸 시각이 비어 있다");
        }
        this.title = requireText(title, "알림 제목", TITLE_MAX);
        this.body = requireText(body, "알림 본문", BODY_MAX);
        this.data = data == null ? Map.of() : Map.copyOf(data);
        this.sentAt = sentAt;
        this.readAt = null;
    }

    /** 읽음으로 한다. 이미 읽었으면 처음 읽은 시각을 둔다. */
    public void markRead(LocalDateTime readAt) {
        if (this.readAt == null) {
            this.readAt = readAt;
        }
    }

    public boolean isRead() {
        return readAt != null;
    }

    private static String requireText(String value, String name, int max) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(name + "이(가) 비어 있다");
        }
        if (value.length() > max) {
            throw new IllegalArgumentException(name + "이(가) " + max + "자를 넘는다");
        }
        return value;
    }
}

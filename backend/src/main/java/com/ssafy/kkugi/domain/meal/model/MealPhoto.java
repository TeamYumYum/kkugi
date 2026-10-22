package com.ssafy.kkugi.domain.meal.model;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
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
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * 회원이 식사를 기록하려고 찍거나 고른 사진(REQ-MEAL-12). 사진 인식 애그리거트에 속하며, 사진 인식이 지연 로딩으로 가리켜 인식 결과를 읽을 때 바이트를 싣지
 * 않는다. 만든 뒤 바뀌지 않고 지우지 않는다(REQ-NF-09, Q-MEAL-12).
 *
 * <p>바이트는 업무 DB에 둔다(S15P31E101-174 플랜 D1, 가정). {@link #getContent()}는 복사하지 않은 배열을 돌려주므로 고치지 않는다.
 */
@Entity
@Table(name = "meal_photo")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class MealPhoto {

    /** 사진 크기 상한 10MiB. FastAPI 인식이 받는 상한과 같다. */
    public static final int MAX_BYTES = 10 * 1024 * 1024;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.VARCHAR)
    @Column(name = "format", nullable = false, length = 30)
    private PhotoFormat format;

    @Column(name = "size_bytes", nullable = false)
    private int sizeBytes;

    @Column(name = "content", nullable = false, length = MAX_BYTES)
    private byte[] content;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    private MealPhoto(PhotoFormat format, byte[] content) {
        this.format = format;
        this.sizeBytes = content.length;
        this.content = content;
    }

    /**
     * 업로드된 바이트로 사진을 만든다. 형식은 앞 바이트로 판별한다.
     *
     * @throws BusinessException 비어 있으면 {@code INVALID_INPUT}, 10MiB를 넘으면 {@code CONTENT_TOO_LARGE},
     *     JPEG·PNG·WebP가 아니면 {@code UNSUPPORTED_MEDIA_TYPE}
     */
    public static MealPhoto of(byte[] content) {
        if (content == null || content.length == 0) {
            throw new BusinessException(ErrorCode.INVALID_INPUT, "사진 파일이 비어 있다");
        }
        if (content.length > MAX_BYTES) {
            throw new BusinessException(ErrorCode.CONTENT_TOO_LARGE, "사진은 10MB 이하여야 한다");
        }
        PhotoFormat format =
                PhotoFormat.detect(content)
                        .orElseThrow(
                                () ->
                                        new BusinessException(
                                                ErrorCode.UNSUPPORTED_MEDIA_TYPE,
                                                "사진은 JPEG, PNG, WebP 형식이어야 한다"));
        return new MealPhoto(format, content);
    }
}

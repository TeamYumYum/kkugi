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
import jakarta.persistence.Transient;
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
 * <p>바이트는 S3 비공개 경로에 두고 DB에는 객체 키만 둔다(S15P31E101-387). {@link #getContent()}는 만들 때 받은 바이트로, 저장소에
 * 올리고 인식 서버에 보낼 때만 쓰며 DB에서 읽은 사진에는 없다. 복사하지 않은 배열이므로 고치지 않는다. 키가 없는 사진은 S3로 옮기기 전에 DB에 바이트로 저장된
 * 것이다(S15P31E101-390).
 *
 * <p>촬영 위치(GPS)는 만들 때 지운다(S15P31E101-328). 그 전에 저장된 사진에는 GPS가 남아 있을 수 있다.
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

    /** S3 객체 키. S3로 옮기기 전에 저장된 사진이면 없다. */
    @Column(name = "object_key", length = 200, unique = true)
    private String objectKey;

    /** 만들 때 받은 바이트. 저장하지 않는다. */
    @Transient private byte[] content;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    private MealPhoto(PhotoFormat format, byte[] content) {
        this.format = format;
        this.sizeBytes = content.length;
        this.content = content;
        this.objectKey = MealPhotoObjectKey.generate(format);
    }

    /**
     * 업로드된 바이트로 사진을 만든다. 형식은 앞 바이트로 판별하고, 촬영 위치(GPS)를 지운 바이트와 새 객체 키를 갖는다({@link PhotoGpsRemover}).
     *
     * @throws BusinessException 비어 있으면 {@code INVALID_INPUT}, 10MiB를 넘으면 {@code CONTENT_TOO_LARGE},
     *     JPEG·PNG·WebP가 아니거나 구조를 읽을 수 없어 GPS가 없다고 확인하지 못하면 {@code UNSUPPORTED_MEDIA_TYPE}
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
        try {
            return new MealPhoto(format, PhotoGpsRemover.remove(content, format));
        } catch (PhotoGpsRemover.BrokenPhotoException e) {
            throw new BusinessException(ErrorCode.UNSUPPORTED_MEDIA_TYPE, "사진 파일을 읽을 수 없다");
        }
    }
}

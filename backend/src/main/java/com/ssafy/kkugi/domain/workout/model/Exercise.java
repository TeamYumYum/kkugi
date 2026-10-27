package com.ssafy.kkugi.domain.workout.model;

import com.ssafy.kkugi.global.error.BusinessException;
import com.ssafy.kkugi.global.error.ErrorCode;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 운동 하나(docs/design/models/workout.md 2장). 행은 Flyway 기준 데이터 마이그레이션이 만들고 고치며, 앱은 읽기만 한다. 그래서 고치는
 * 메서드가 없고, 생성자는 테스트 데이터용이다. 같은 규칙을 DB의 NOT NULL·CHECK 제약도 지킨다.
 *
 * <p>created_at·updated_at은 DB 기본값으로 채우므로 매핑하지 않는다.
 */
@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Exercise {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 10)
    private String sourceId;

    @Column(nullable = false, length = 100)
    private String nameKo;

    @Column(nullable = false, length = 100)
    private String nameEn;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private BodyPart bodyPart;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private Equipment equipment;

    /** 제공 여부. 운동은 지우지 않고 제공을 멈춘다(REQ-WORKOUT-28). */
    @Column(name = "is_active", nullable = false)
    private boolean active;

    @Embedded private ExerciseRecordingPolicy recordingPolicy;

    /** 시작 자세 그림 파일 이름. 원본에 그림이 없으면 null이다. */
    @Column(length = 50)
    private String startImage;

    /** 끝 자세 그림 파일 이름. 원본에 그림이 없으면 null이다. */
    @Column(length = 50)
    private String endImage;

    public Exercise(
            String sourceId,
            String nameKo,
            String nameEn,
            BodyPart bodyPart,
            Equipment equipment,
            boolean active,
            ExerciseRecordingPolicy recordingPolicy) {
        this(sourceId, nameKo, nameEn, bodyPart, equipment, active, recordingPolicy, null, null);
    }

    /** 이름·부위·장비가 하나라도 비면 만들 수 없다(docs/design/models/workout.md 1.1). */
    public Exercise(
            String sourceId,
            String nameKo,
            String nameEn,
            BodyPart bodyPart,
            Equipment equipment,
            boolean active,
            ExerciseRecordingPolicy recordingPolicy,
            String startImage,
            String endImage) {
        if (isBlank(sourceId)
                || isBlank(nameKo)
                || isBlank(nameEn)
                || bodyPart == null
                || equipment == null
                || recordingPolicy == null) {
            throw new BusinessException(
                    ErrorCode.INVALID_INPUT, "운동에는 원본 ID, 이름, 부위, 장비와 기록 기준이 있어야 한다");
        }
        this.sourceId = sourceId;
        this.nameKo = nameKo;
        this.nameEn = nameEn;
        this.bodyPart = bodyPart;
        this.equipment = equipment;
        this.active = active;
        this.recordingPolicy = recordingPolicy;
        this.startImage = startImage;
        this.endImage = endImage;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }
}

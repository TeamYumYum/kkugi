-- Admin 검수 결과(논리 ERD 7장, 모델 문서 docs/design/models/admin.md 2장, S15P31E101-203).
-- 쌍은 Meal의 사진 인식 ID로 가리키고, 쌍 하나에 결과 하나다(유일 키). 동시에 두 검수가 들어와도 한 건만 저장된다.
-- photo_recognition_id와 reviewer_id는 다른 컨텍스트 참조라 외래 키를 선언하지 않는다(스키마 규칙 5장).
-- 검수 결과는 만든 뒤 바뀌지 않으므로 updated_at을 두지 않는다. created_at이 검수 시각이다.
-- 승인이면 반려 사유가 없고, 반려면 네 사유 가운데 하나가 반드시 있다(Q-ADMIN-04).
-- CHECK는 결과가 NULL이면 통과시키므로, 반려 쪽에 reject_reason IS NOT NULL을 따로 적는다(NULL IN (...)은 NULL이다).

CREATE TABLE correction_review (
    id                    BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    photo_recognition_id  BIGINT UNSIGNED NOT NULL,
    reviewer_id           BIGINT UNSIGNED NOT NULL,
    decision              VARCHAR(30)     NOT NULL,
    reject_reason         VARCHAR(30)     NULL,
    created_at            DATETIME(6)     NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT uk_correction_review_photo_recognition_id UNIQUE (photo_recognition_id),
    CONSTRAINT ck_correction_review_decision CHECK (decision IN ('APPROVED', 'REJECTED')),
    CONSTRAINT ck_correction_review_reject_reason CHECK (
        (decision = 'APPROVED' AND reject_reason IS NULL)
        OR (decision = 'REJECTED'
            AND reject_reason IS NOT NULL
            AND reject_reason IN ('PHOTO_UNUSABLE', 'WRONG_VALUE', 'NOT_FOOD', 'OTHER')))
) ENGINE = InnoDB DEFAULT CHARSET = utf8mb4 COLLATE = utf8mb4_0900_ai_ci;

-- 탈퇴한 회원의 사진 인식과 사진 식사에서 회원 ID를 지워 비식별화한다(S15P31E101-283, REQ-NF-09, Q-NF-04).
-- 사진·예측·회원이 고친 값은 서비스를 종료할 때까지 남기고 모델 학습과 관리자 검수에 쓴다. 그 밖의 식사는 탈퇴 때 지운다.
-- NOT NULL을 푸는 확장 변경이다. 이전 코드는 회원 ID를 항상 채워 쓰므로 이 파일을 적용한 뒤 되돌려도 INSERT와 CHECK가 실패하지 않는다(스키마 규칙 7장).
-- 데이터는 바꾸지 않는다. 기존 행은 모두 회원 ID가 있다.

ALTER TABLE meal_photo_recognition
    MODIFY COLUMN member_id BIGINT UNSIGNED NULL;

-- 회원 ID가 없는 식사는 사진 인식을 가리키는 식사뿐이다. 사진 없는 식사는 탈퇴 때 지우므로 회원 ID 없이 남지 않는다.
ALTER TABLE meal
    MODIFY COLUMN member_id BIGINT UNSIGNED NULL,
    ADD CONSTRAINT ck_meal_member_id_or_photo CHECK (member_id IS NOT NULL OR photo_recognition_id IS NOT NULL);

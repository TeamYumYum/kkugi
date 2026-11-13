-- 한 사진에서 탐지한 영역이 최대 6개가 되어 식사의 후보 수 시점 값이 최대 18(6영역 x 후보 3개)이 된다(S15P31E101-661).
-- 열의 뜻(연결한 사진 인식의 후보 수 합)과 열은 그대로 두고 상한만 넓힌다. 사진 인식이 없는 식사는 0이어야 한다는 조건도 그대로다.
-- 넓히는 변경이라 이전 코드의 INSERT(0~3)도 그대로 통과한다. 열 삭제는 하지 않는다(스키마 규칙 7장, 블루·그린 전환 중 이전 코드가 이 열에 쓴다).
-- MySQL DDL은 문장마다 커밋되므로 삭제와 추가를 한 문장에 둔다. 중간에 실패해도 제약이 없는 상태가 남지 않는다.
ALTER TABLE meal
    DROP CHECK ck_meal_photo_candidate_count,
    ADD CONSTRAINT ck_meal_photo_candidate_count CHECK (
        photo_candidate_count BETWEEN 0 AND 18
        AND (photo_recognition_id IS NOT NULL OR photo_candidate_count = 0));

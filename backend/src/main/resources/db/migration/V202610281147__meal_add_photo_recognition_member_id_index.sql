-- 탈퇴 정리의 회원 ID 지우기(`update meal_photo_recognition set member_id = null where member_id = ?`)가 테이블 전체를 훑고
-- 커밋까지 훑은 행을 잠그지 않도록 회원 ID 인덱스를 더한다(S15P31E101-311, S15P31E101-290 리뷰 U1, REQ-MEMBER-10).
-- 인덱스를 더하기만 하는 확장 변경이라 이전 코드도 그대로 돈다(스키마 규칙 7장). 데이터는 바꾸지 않는다.
-- MySQL 8.4는 이 변경을 온라인 DDL로 처리해 그동안 사진 인식 저장을 막지 않는다. 시작과 끝에만 짧은 메타데이터 잠금이 걸린다.

ALTER TABLE meal_photo_recognition
    ADD INDEX idx_meal_photo_recognition_member_id (member_id);

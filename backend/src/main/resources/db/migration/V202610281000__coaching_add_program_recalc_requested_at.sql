-- 코칭 계획에 재계산 대기와 갱신 시각을 더한다(S15P31E101-313, REQ-COACH-17, 모델 문서 1.1·2.2).
-- recalc_requested_at은 프로필이 바뀐 뒤 회원의 선택을 기다리는 시각이다. 열린 버전에만 두고, 회원이 고르면 비운다.
-- 이제 program 행은 버전 닫기와 대기 켜기·끄기로 갱신되므로 updated_at을 둔다(스키마 규칙 2장).
-- V202610201500 머리 주석의 "재계산 대기는 REQ-COACH-17 작업에서 더한다"를 이 파일이 채운다.
--
-- updated_at의 기존 행 값은 이 ALTER의 실행 시각이 된다. created_at과 맞추는 백필은 다음 파일에서 한다
-- (스키마 변경과 데이터 변경을 섞지 않는다, 스키마 규칙 7장).

ALTER TABLE program
    ADD COLUMN recalc_requested_at DATETIME(6) NULL,
    ADD COLUMN updated_at          DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6);

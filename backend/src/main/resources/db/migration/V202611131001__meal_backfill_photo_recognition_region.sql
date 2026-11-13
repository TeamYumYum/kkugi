-- 기존 사진 인식 후보와 항목을 영역 구조로 옮긴다(S15P31E101-660 플랜 Q4 안 B, 사용자 결정 2026-11-13).
-- 이전 계약에서 후보는 "사진 속 서로 다른 음식"이었다. 그래서 옛 후보 순위 n을 영역 n의 1순위로 옮기고, 그 후보에서 온 항목도 (n, 1)로 옮긴다.
-- 이렇게 옮기면 한 영역에서 항목 하나 규칙을 지키고, 옛 식사의 수정 여부도 이전과 같다.
-- 스키마 변경과 데이터 변경을 같은 파일에 두지 않는다(스키마 규칙 7장). 배포 직전 한 번만 돈다. 이 파일 적용 전의 행만 옮기며,
-- 배포 뒤 새 코드가 쓴 행(영역 1의 2·3순위)은 옛 의미가 아니므로 이 파일을 다시 돌리면 안 된다.
-- 이전 뒤에는 옛 코드로 되돌릴 수 없다. 옛 코드는 한 사진 인식에 순위 1이 여럿인 후보를 읽지 못한다. 되돌려야 하면 앞으로 고치는 마이그레이션으로 처리한다.
UPDATE meal_photo_recognition_candidate
SET region_no      = candidate_rank,
    candidate_rank = 1
WHERE region_no = 1
  AND candidate_rank > 1;

UPDATE meal_item
SET candidate_region_no = candidate_rank,
    candidate_rank      = 1
WHERE candidate_rank IS NOT NULL
  AND candidate_region_no IS NULL;

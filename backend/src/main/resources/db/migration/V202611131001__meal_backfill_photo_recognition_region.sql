-- 기존 사진 인식 후보와 항목을 영역 구조로 옮긴다(S15P31E101-660 플랜 Q4 안 B, 사용자 결정 2026-11-13).
-- 이전 계약에서 후보는 "사진 속 서로 다른 음식"이었다. 그래서 옛 후보 순위 n을 영역 n의 1순위로 옮기고, 그 후보에서 온 항목도 (n, 1)로 옮긴다.
-- 이렇게 옮기면 한 영역에서 항목 하나 규칙을 지키고, 옛 식사의 수정 여부도 이전과 같다.
-- 스키마 변경과 데이터 변경을 같은 파일에 두지 않는다(스키마 규칙 7장). 이미 옮긴 행은 조건에 걸리지 않으므로 다시 돌려도 결과가 같다.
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

# datasets — 데이터셋 빌드

학습용 데이터셋을 만든다. 1회전(S15P31E101-84)은 공개 데이터셋(AI Hub 74번)으로 돌리고, 2회전부터 관리자 웹에서
**승인된 수정 데이터**(예측 vs 수정)를 같은 출력 형식으로 합류시킨다.

- 수정 데이터 입력: Spring 업무 DB의 `meal_prediction`·`meal_correction`·`correction_review`(승인분). **읽기 전용** 계정으로 접근한다(미구현).
- 출력: 이미지 경로·라벨 목록과 학습/검증/평가 분할. 버전 태그를 MLflow run 태그로 남긴다.
- 원본 이미지와 빌드 산출물은 커밋하지 않는다. 기본 저장 위치는 저장소 밖(예: `C:\aihub\datasets`)이다.
- 평가 분할은 버전 간 비교가 가능하게 고정한다(클래스 안에서 세트 id를 해시 순으로 늘어놓고 80/10/10으로 자르는 층화 분할, 결정적).

## AI Hub 74번 음식분류 빌드 (`aihub74_build.py`)

입력은 AI Hub에서 받은 zip 그대로다. 데이터 분석과 규칙의 근거는 `plans/vision-training-plan.md`(미커밋)에 있다.

```bash
python ml/datasets/aihub74_build.py \
    --images "<...>/2.Validation/원천데이터/*.zip" \      # 글롭은 스크립트가 직접 푼다(PowerShell·cmd에서도 동작)
    --labels "<...>/2.Validation/라벨링데이터/음식분류_라벨링_VAL_1223_add.zip" \
    --nutrition-xlsx "<...>/9.칼로리데이터셋/44.음식분류_AI_데이터_영양DB.xlsx" \
    --out C:/aihub/datasets            # 그 아래 aihub74-val-v1/ 생성
```

| 산출물 | 내용 |
| --- | --- |
| `raw/<code>/*.jpg` | 원본 보관. 2중 zip(안에 대분류별 zip)은 풀어서 평탄화한다 |
| `work1024/<code>/*.jpg` | 긴 변 1024px 작업본(JPEG 품질 90). 학습은 이쪽을 읽고 크롭·리사이즈는 학습 시점에 한다 |
| `labels.csv` | 사진 1장당 한 줄: `stem, set_id, code, split, 원본·작업본 크기, dish 상자, food 상자(작업본 좌표), multi_food` |
| `split.json` | 세트 id → `train`/`val`/`test`(클래스별 80/10/10 층화). `_0`·`_1`(같은 음식의 정위·측위)은 항상 같은 분할 |
| `classes.json` | 코드 → 이름, 1인분 중량(g), 영양 14항목. 영양DB xlsx는 코드 열이 없어 **행 순서 = 코드 오름차순**으로 짝짓는다 |
| `stats.json` | 클래스별 분할 수, 평가 15장 미만 클래스, xlsx·xml 이름 불일치, 리사이즈 오류 |

- 라벨 좌표가 원본 픽셀 기준이라 EXIF 회전을 적용하지 않는다. 학습 쪽도 같은 규칙을 써야 한다.
- 음식 상자는 xml의 `dish`가 아닌 객체 중 가장 큰 것이고, 클래스는 폴더 코드다.
- `MLFLOW_TRACKING_URI`가 있으면 experiment `datasets`에 run을 만들어 태그 `dataset_version`과 `stats.json`·`classes.json`·`split.json`을 올린다. 없으면 건너뛴다.
- 재실행하면 완료 표시(`raw/.extracted_<zip>`)가 있는 zip과 손상되지 않은 작업본은 건너뛴다. 내부 zip을 푸는 도중 멈췄으면
  `_inner/`에 남은 zip부터 이어서 푼다. 원본 zip은 `--delete-zips`를 줄 때만 지운다.
- 분할은 같은 입력에서 항상 같다. 다만 클래스 안 순위로 자르므로 세트가 늘거나 줄면 경계 세트의 분할이 바뀔 수 있다.
  **다음 데이터셋 버전은 이전 `split.json`을 이어받고 새 세트만 배정**해야 버전 간 평가 비교가 유지된다(S15P31E101-86·89에서 설계).

검증: `python -m pytest ml/datasets/tests -q` (실제 데이터 없이 합성 입력으로 돈다).

할 일: 승인 수정 데이터 빌드(DB 읽기), 71564번 실중량 전처리(S15P31E101-89).

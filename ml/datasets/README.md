# datasets — 데이터셋 빌드

학습용 데이터셋을 만든다. 1회전은 공개 데이터셋(AI Hub 74번, 이어서 71564번 통합)으로 돌린다(S15P31E101-84).
2회전부터는 관리자 웹에서 **승인된 수정 데이터**(예측 vs 수정)를 같은 출력 형식으로 합류시킨다.

- 수정 데이터 입력: Spring 관리자 API `GET /api/v1/admin/correction-pairs/approved`의 응답을 저장한 파일이다. ml은 업무 DB를 읽지 않는다.
  빌드는 아래 "승인 수정 쌍 빌드" 절(`correction_build.py`)에 있다.
- 출력: 이미지 경로·라벨 목록과 학습/검증/평가 분할. 버전 태그를 MLflow run 태그로 남긴다.
- 원본 이미지와 빌드 산출물은 커밋하지 않는다. 기본 저장 위치는 저장소 밖(예: `C:\aihub\datasets`)이다.
- 평가 분할은 버전 간 비교가 가능하게 고정한다. 분할 방식은 클래스 안에서 세트 id를 해시 순으로 늘어놓고 80/10/10으로 자르는 층화 분할이다.
  이 분할은 결정적이다.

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
| `work1024/<code>/*.jpg` | 긴 변 1024px 작업본(JPEG 품질 90). 학습은 이쪽을 읽는다. 크롭·리사이즈는 학습 시점에 한다 |
| `labels.csv` | 사진 1장당 한 줄: `stem, set_id, code, split, 원본·작업본 크기, dish 상자, food 상자(작업본 좌표), multi_food` |
| `split.json` | 세트 id별 `train`/`val`/`test` 배정(클래스별 80/10/10 층화). `_0`·`_1`(같은 음식의 정위·측위)은 항상 같은 분할이다 |
| `classes.json` | 코드별 이름, 1인분 중량(g), 영양 14항목. 영양DB xlsx에는 코드 열이 없다. 그래서 **행 순서 = 코드 오름차순**으로 짝짓는다 |
| `stats.json` | 클래스별 분할 수, 평가 15장 미만 클래스, xlsx·xml 이름 불일치, 리사이즈 오류, 퇴화 상자 수 |

- v1/v2는 EXIF 미적용 레거시 데이터다. 회전 사진에서 XML 좌표가 어긋나므로 신규 학습에는 아래 v3 교정 절차를 사용한다.
- 음식 상자는 xml의 `dish`가 아닌 객체 중 가장 큰 것이다. 클래스는 폴더 코드다.
- 작업본 좌표에서 너비나 높이가 8px(`MIN_BOX_PX`, 학습 `crop_box`와 같은 값) 미만인 상자는 라벨 오류로 보고 비운다.
  학습은 음식 상자가 없으면 dish 상자, 그것도 없으면 전체 사진을 쓴다.
- `MLFLOW_TRACKING_URI`가 있으면 experiment `datasets`에 run을 만들어 태그 `dataset_version`과 `stats.json`·`classes.json`·`split.json`을 올린다. 없으면 건너뛴다.
- 재실행하면 완료 표시(`raw/.extracted_<zip>`)가 있는 zip과 손상되지 않은 작업본은 건너뛴다. 내부 zip을 푸는 도중 멈췄으면
  `_inner/`에 남은 zip부터 이어서 푼다. 원본 zip은 `--delete-zips`를 줄 때만 지운다.
- 분할은 같은 입력에서 항상 같다. 다만 클래스 안 순위로 자르므로 세트가 늘거나 줄면 경계 세트의 분할이 바뀔 수 있다.
  **다음 데이터셋 버전은 이전 `split.json`을 이어받고 새 세트만 배정**해야 버전 간 평가 비교가 유지된다(S15P31E101-86·89에서 설계).
  예외는 G2 승인(S15P31E101-427 7장, 2026-10-31)을 받은 누수 없는 분할 v2 한 건이다. 아래 "누수 없는 분할 v2" 절을 본다.

## 다음 버전 파생 (`aihub74_derive.py`)

이미 빌드한 버전에서 같은 음식 클래스를 합친 다음 버전을 만든다. zip을 다시 풀거나 작업본을 다시 만들지 않는다.

```bash
python ml/datasets/aihub74_derive.py --base C:/aihub/datasets/aihub74-val-v1 --version aihub74-val-v2
```

- 병합표 [`aihub74_merges.csv`](aihub74_merges.csv)(`code,into,reason`)의 `code` 사진을 `into` 클래스로 옮긴다.
  병합표에는 이름만 다른 같은 음식만 넣는다. 영양이 다른 비슷한 음식(순대국밥·순대국 등)은 합치지 않는다.
  합친 클래스의 이름·1인분 중량·영양은 `into` 값을 쓴다. `classes.json`에는 `merged_from`을 남긴다.
  연쇄(대표 코드가 다시 합쳐짐), 자기 자신, 중복은 거부한다.
- 분할은 base의 `split.json`을 그대로 이어받는다. 그래서 base와 test 사진이 같아 버전 사이 비교가 된다.
- `labels.csv`의 `raw_path`·`work_path`는 새 디렉터리 기준 상대 경로로 base의 파일을 가리킨다. base 디렉터리를 지우거나 옮기지 않는다.
- 퇴화 상자 규칙을 다시 적용한다. `stats.json`에는 `base_version`, `merges`(코드별 옮긴 사진 수), `degenerate_boxes`를 남긴다.
- v2(`aihub74-val-v2`, S15P31E101-92): 4쌍 병합으로 396 클래스, 사진 79,990장, 퇴화 상자 food 1·dish 2.

검증: `python -m pytest ml/datasets/tests -q` (실제 데이터 없이 합성 입력으로 돈다).

할 일: 71564번 실중량 전처리(S15P31E101-89). 승인 수정 데이터 빌드는 Spring 내보내기 API로 구현했다(S15P31E101-744).

## 승인 수정 쌍 빌드 (correction_build.py, S15P31E101-744)

관리자가 승인한 예측·수정 쌍으로 학습 데이터셋을 만든다(REQ-ADMIN-09). ml은 업무 DB를 직접 읽지 않는다.
수정 여부는 Spring이 계산하므로, 사람이 Spring 내보내기 API 응답을 파일로 저장하고 그 파일로 빌드한다.
결정의 출처는 Jira S15P31E101-744다. 아래 규칙이 그 결정의 요지다.

1. 관리자 토큰으로 승인 쌍 전체를 받아 저장한다. 응답의 사진 주소는 10분 뒤 만료된다.

   ```bash
   curl -sf -H "Authorization: Bearer <관리자 토큰>" \
       https://<서버>/api/v1/admin/correction-pairs/approved -o approved.json
   ```

2. 저장한 바로 뒤에 빌드한다. 빌드가 사진을 `raw/`로 내려받는다. 사진 하나라도 내려받지 못하면 빌드가 멈춘다.
   이때는 1번부터 다시 해서 같은 `--version`으로 돌린다. 이미 받은 원본은 `raw/`에 남아 다시 받지 않는다.

   ```bash
   python ml/datasets/correction_build.py --export approved.json --version correction-v1 --out C:/aihub/datasets
   # 다음 버전은 이전 분할을 이어받는다
   python ml/datasets/correction_build.py --export approved.json --version correction-v2 --out C:/aihub/datasets \
       --inherit-split C:/aihub/datasets/correction-v1/split.json
   ```

입력 파일은 응답 봉투 전체(`{"success", "data": {"items"}}`)나 `data`만 담은 파일 모두 받는다.

| 산출물 | 내용 |
| --- | --- |
| `raw/<사진 인식 ID>.jpg` | 내려받은 원본. 파일이 있으면 다시 받지 않는다. 그래서 주소가 만료된 뒤에도 같은 버전을 다시 빌드할 수 있다 |
| `work1024/<사진 인식 ID>.jpg` | EXIF 방향을 적용한 긴 변 1024px 작업본(JPEG 품질 90) |
| `labels.csv` | 라벨이 붙은 영역 1개당 한 줄. 74 열에 `source, region_no, corrected, deleted, model_code`를 더한다. `stem`은 `<사진 인식 ID>_r<영역 번호>`, `set_id`는 사진 인식 ID다. `model_code`는 회원이 고른 후보의 모델 클래스 코드이고, 후보의 음식이 항목과 다르면(검색으로 바꿈) 비운다 |
| `split.json` | 사진 인식 ID별 `train`/`val`/`test` |
| `classes.json` | `food-<음식 목록 ID>`별 `name`, `food_id` |
| `stats.json` | 아래 통계 |

- 라벨은 영역 번호(`candidateRegionNo`)가 같은 지금 항목의 음식이다. 클래스 코드는 `food-<음식 목록 ID>`다.
  같은 ID의 이름이 쌍마다 다르면 가장 많은 이름을 쓰고, 동률이면 가나다순 첫 이름을 쓴다. 다른 이름은 `stats.name_variants`에 남는다.
- 수정하지 않은 승인 쌍(`corrected=0`)과 회원이 지운 식사의 승인 쌍(`deleted=1`)도 넣는다.
- 상자는 정방향 사진 기준 0~1 값을 작업본 픽셀로 바꿔 `food_*` 열에 쓴다. 사진 전체 영역이면 비운다.
  8px(`MIN_BOX_PX`) 미만인 상자는 영역이 하나인 사진이면 비우고, 영역이 둘 이상인 사진이면 행을 만들지 않는다(`degenerate_box`).
  학습은 상자가 비면 사진 전체를 쓰므로, 다른 음식이 함께 찍힌 사진 전체에 한 음식의 라벨이 붙지 않게 하려는 것이다.
  `dish_*` 열은 비운다. `multi_food`는 영역이 둘 이상이거나 추가 항목(`added_item`)이 있는 사진이면 1이다.
  `raw_w`·`raw_h`는 통합 빌드처럼 EXIF 적용 전 크기다.
- 분할 단위는 사진이다. 같은 사진의 영역은 같은 분할이다. 사진은 영역 번호가 가장 작은 행의 클래스로 층화하고,
  클래스 안에서 해시 순 80/10/10으로 자른다(`aihub74_build.assign_splits`).
- `--inherit-split`을 주면 이전 `split.json`에 있는 사진은 그 분할을 유지한다. 새 사진은 클래스마다 해시 순으로 한 장씩
  배정한다. 각 사진은 그 사진까지 센 클래스 전체(이어받은 사진 + 새 사진)의 80/10/10 목표에 가장 모자란 분할로 간다.
  동률이면 train, val, test 순으로 고른다. 새 사진만 80/10/10으로 자르면 버전마다 클래스당 1~2장씩 들어올 때
  val·test가 계속 비기 때문이다. 클래스 사진이 10장 안팎이 되면 val·test가 1장씩 생긴다.
  이번 내보내기에 없는 이전 사진은 `split.json`에 남기지 않고 `stats.split.previous_photos_absent`로 센다.
- 같은 승인 쌍이면 `labels.csv`·`classes.json`·`split.json`·`stats.json`의 바이트가 같다. 사진 주소의 서명이 달라도 같다.
  사진 주소와 실행 시각은 산출물에 쓰지 않는다. `stats.input_sha256`은 사진 주소를 뺀 항목을 사진 인식 ID 순, 키 정렬 JSON으로 만든 해시다.
- 같은 내보내기(같은 `input_sha256`)로 같은 버전 디렉터리에 다시 돌리면 `raw/`를 재사용하고 산출물을 다시 쓴다.
  기존 `stats.json`의 `input_sha256`이 다르면 거부한다. 한 버전 이름은 한 입력만 가리키므로 새 `--version` 이름을 쓴다.
  이 빌더가 쓰지 않는 파일이 있거나 다른 빌더의 `stats.json`이 있는 경로도 거부한다.
  빌드 중에는 `BUILDING` 표시가 있고 `stats.json`이 없다.
- 다음 경우는 빌드를 멈추고 종료 코드 2로 끝낸다. 이때 새 `stats.json`은 생기지 않는다.
  - 입력 형식 오류: 시각(`approvedAt`·`eatenAt`)에 오프셋이 없거나, 상자 값이 0~1 유한수가 아니거나,
    `personalFood`가 true·false가 아니다. 사진을 받거나 이전 `stats.json`을 지우기 전에 멈춘다.
  - 다른 내보내기로 만든 버전 디렉터리: 위와 같이 이전 `stats.json`을 지우기 전에 멈춘다.
  - 사진 내려받기 실패(네트워크 오류, 만료된 주소): 받은 원본은 `raw/`에 남는다. 다시 내보내 같은 버전으로 돌린다.
    받은 시점에 따라 일부 사진이 빠지면 같은 승인 쌍이 같은 데이터셋이 되지 않기 때문이다.
- `MLFLOW_TRACKING_URI`가 있으면 experiment `datasets`에 run을 만든다. 태그는 `dataset_version`·`input_sha256`이고,
  `stats.json`·`classes.json`·`split.json`을 올린다. 없으면 건너뛴다.

제외 사유는 다음과 같다. 제외된 것은 행을 만들지 않는다. 사유별 수는 `stats.excluded`에, 해당 사진 인식 ID는
`stats.excluded_photo_recognition_ids`에 남는다.

| 사유 | 단위 | 조건 |
| --- | --- | --- |
| `unlisted_food` | 영역 | 영역의 항목이 음식 목록 밖이다(`foodId` 없음). 자유 입력 이름은 흔들려서 라벨로 쓰지 않는다 |
| `personal_food` | 영역 | 영역의 항목이 회원의 개인 음식이다(`personalFood: true`). `foodId`가 있어도 회원마다 다른 음식이라 클래스로 만들지 않는다. 필드가 없으면 공용 음식으로 본다 |
| `region_removed` | 영역 | 영역에서 온 항목이 없다(회원이 뺌) |
| `region_ambiguous` | 영역 | 영역에서 온 항목이 둘 이상이다 |
| `unknown_region` | 항목 | 항목의 영역 번호가 쌍의 영역 목록에 없다 |
| `added_item` | 항목 | 후보에 없던 추가 항목이다(`candidateRegionNo` 없음). 상자가 없다 |
| `degenerate_box` | 영역 | 영역이 둘 이상인 사진에서 영역 상자가 8px(`MIN_BOX_PX`) 미만이다 |
| `no_photo` | 쌍 | 사진 주소가 없고 `raw/`에도 원본이 없다 |
| `photo_error` | 쌍 | 받은 사진의 디코딩이나 EXIF 적용에 실패했다. 깨진 파일은 `raw/`에 남기지 않는다. 내려받기 실패는 제외가 아니라 빌드를 멈춘다 |

`no_photo`·`photo_error`는 라벨이 붙은 영역이 하나 이상인 쌍만 센다. 라벨이 붙은 영역이 없는 쌍은 사진을 받지 않는다.

`stats.json`의 주요 항목은 다음과 같다.

- `pairs`: 내보내기 쌍 수(`export`), 행이 생긴 쌍 수(`included`)와 그 가운데 수정·비수정·지운 식사 쌍 수
- `rows`, `rows_by_kind`(수정·비수정·지운 식사 행 수), `classes`, `split_counts`, `photo_split_counts`, `per_class`(클래스별 분할 행 수)
- `period`: 포함된 쌍의 식사 시각(`eaten_at`)과 승인 시각(`approved_at`)의 최소·최대. 시간대가 달라도 시각으로 비교한다
- `excluded`, `boxes`(사진 전체 행 `whole_photo`, 영역이 하나인 사진의 퇴화 상자 `degenerate`), `model_versions`(`이름:버전`별 쌍 수)
- `split`: 이전 `split.json`의 SHA-256, 이어받은 사진 수, 새 사진 수, 이번에 없는 이전 사진 수
- `preprocessing.exif_transpose`가 true이므로 학습 설정도 `exif_transpose: true`여야 한다

검증: `python -m pytest ml/datasets/tests/test_correction_build.py -q`(합성 내보내기와 사진, 네트워크 없음).

## 승인 쌍 재학습 입력과 평가셋 (correction_compose.py, S15P31E101-760)

승인 수정 쌍 데이터셋을 운영 모델의 이어 학습 입력과 별도 평가셋으로 바꾼다(REQ-ADMIN-10·11, Q-ADMIN-09).
결정의 출처는 Jira S15P31E101-760이다. 기준 모델의 클래스를 그대로 쓰고 새 클래스는 만들지 않는다.
그래서 분류 헤드와 클래스 순서가 바뀌지 않고, 운영 모델에서 바로 이어 학습한다.

합치기는 학습할 서버에서 돌린다. `root/`의 링크 대상이 절대 경로라서 다른 PC에서 합친 폴더를 옮기면 링크가 깨지기 때문이다.

```bash
python ml/datasets/correction_compose.py --base <기준 학습 입력> --base-image-root <기준 image_root> \
    --correction <데이터셋 폴더>/correction-v1 --classes <운영 모델 run의 classes.json> --out <합친 입력>
```

| 옵션 | 내용 |
| --- | --- |
| `--base` | 기준 학습 입력. 분할 v2 변환 결과(`training.w09a.split_v2_labels` 또는 `aihub242_build compose` 출력)다 |
| `--base-image-root` | 기준 학습의 `image_root`. 변환기 출력이면 union 빌드 폴더, 242 compose 출력이면 그 `root/`다. 없으면 `--base` |
| `--correction` | 승인 쌍 데이터셋 버전 폴더(`correction_build.py` 출력) |
| `--classes` | 이어 학습할 기준 모델의 `classes.json`. run의 목록형과 데이터셋의 사전형 모두 받는다 |
| `--label-foods` | 사진 라벨 대응표. 기본값은 `backend/src/main/resources/meal/photo-label-foods.csv`다 |
| `--out` | 출력 폴더. 없거나 비어 있어야 한다 |

| 산출물 | 내용 |
| --- | --- |
| `labels.csv` | 기준 행을 그대로 앞에 둔다. 그 뒤에 기준 모델 클래스에 대응된 승인 쌍 train·val 행을 더한다. 승인 쌍 행의 `code`는 모델 코드이고, 원래 코드(`food-<ID>`)는 `correction_code` 열에 남는다. 상자(`food_*`)는 그대로다 |
| `classes.json` | 기준 학습 입력의 `classes.json` 사본(바이트 같음) |
| `stats.json` | 기준 `stats.json`에 `correction` 절을 더한다. `split_version`·`freeze_record_sha256`은 기준 값이고, `dataset_version`은 `<기준 버전>+<승인 쌍 버전>`이다 |
| `root/` | 학습 `image_root`. `root/<기준 사진 폴더>`(예: `work1024`)는 기준 image_root의 같은 폴더를, `root/correction`은 승인 쌍 데이터셋 폴더를 가리키는 심볼릭 링크다 |
| `correction-eval/` | 승인 쌍 평가셋. 대응된 test 행만 담은 `labels.csv`, 기준 `classes.json` 사본, `stats.json`과 `correction` 링크가 있다 |

- 사진 경로: 승인 쌍 행의 `work_path`·`raw_path`는 앞에 `correction/`을 붙인다(`correction/work1024/<사진 인식 ID>.jpg`).
  학습은 `image_root / work_path`로, `eval_classifier.py split`은 데이터셋 폴더 `/ work_path`로 사진을 찾는다. 그래서 학습은
  `root/correction` 링크로, 평가셋은 `correction-eval/correction` 링크로 같은 경로를 푼다. 사진은 복사하지 않는다.
  242 compose처럼 심볼릭 링크를 쓰므로 링크를 만들 수 없는 환경(Windows 개발자 모드 꺼짐)에서는 종료 코드 2로 멈춘다.
  출력을 쓰는 도중에 실패하면 이번 실행이 만든 파일과 링크를 지운다. 링크 대상의 사진은 지우지 않는다. 그래서 원인을 고친 뒤
  같은 `--out`으로 다시 돌린다.
- 음식 이름으로 대응한다. 음식 ID는 환경마다 다르기 때문이다. Spring이 인식 이름을 음식에 잇는 세 단계를 거꾸로 적용해,
  승인 쌍 음식 이름 F와 이어지는 모델 클래스 이름 L을 모두 모은다.
  1. L과 F가 같다.
  2. L에서 모든 공백 문자를 지운 값이 F에서 일반 공백만 지운 값과 같다(Spring `comparisonKey`와 `replace(name, ' ', '')`).
  3. 대응표에서 공백을 지운 `label`이 공백을 지운 L과 같은 행의 `food_name`이 F와 같다. Spring은 이 행의 `source_id`로 음식을
     찾지만, 내보내기에는 원본 식품코드가 없어 `food_name`으로 대신한다. `food_name`이 시드 음식 이름과 같다는 것은
     Spring `PhotoLabelFoodsTest`가 CI에서 확인한다. 그래서 `food_name`은 공백을 지우지 않고 그대로 비교한다.
- Spring은 앞 단계에서 다른 음식에 이어진 이름을 뒤 단계로 넘기지 않는다. ml은 음식 목록 전체를 모르므로 이 우선순위는 보지 않는다.
- 기준 모델 클래스의 코드 집합이 기준 입력 `labels.csv`의 코드 집합과 다르면 거부한다. 이어 학습의 클래스 순서가 어긋나기 때문이다.
- 같은 입력이면 `labels.csv`·`classes.json`·`stats.json`과 `correction-eval/`의 세 파일 바이트가 같다. 실행 시각과 기계 경로는
  쓰지 않는다. 입력 파일은 `correction.inputs`에 SHA-256으로만 남긴다. `root/` 링크 대상만 절대 경로다.
- 다음 경우는 출력을 쓰기 전에 멈추고 종료 코드 2로 끝낸다.
  - 기준 입력에 `BUILDING` 표시가 있거나, `stats.json`에 `split_version`·`freeze_record_sha256`이 없거나, train·val이 아닌 행이 있다.
  - 기준 입력이 이미 승인 쌍을 합친 결과다(`stats.json`에 `correction` 절이 있다).
  - 승인 쌍 데이터셋이 `correction_build.py` 출력이 아니거나 `BUILDING` 표시가 있다.
  - 두 입력의 `preprocessing.exif_transpose`가 다르거나, 출력 폴더가 비어 있지 않거나, 봉인 경로(`vision-sealed`)다.

행의 모델 코드는 다음 순서로 정한다. 정한 방법별 행 수는 `correction.label_source`에 남는다.

1. `model_code`(회원이 고른 후보의 모델 코드)가 기준 모델 클래스에 있으면 그 코드를 쓴다(`candidate_code`). 음식 이름만으로는 피자 씬·팬, 꼬마·일반김밥 같은 변형을 가릴 수 없기 때문이다. 대응표에서 같은 음식을 가리키는 라벨 29개(14묶음)가 이 경우다.
2. 그렇지 않으면(검색으로 고른 음식, 코드가 기준 모델에 없음) 음식 이름으로 대응한다(`food_name`).

제외 사유는 다음과 같다. 제외된 승인 쌍 행은 학습 입력과 평가셋 어디에도 넣지 않는다. 두 사유 모두 2번 이름 대응에서만 생긴다.

| 사유 | 조건 |
| --- | --- |
| `no_model_class` | 음식 이름과 이어지는 기준 모델 클래스가 없다 |
| `ambiguous_model_class` | 음식 이름과 이어지는 기준 모델 클래스가 둘 이상이다(예: 대응표의 두 라벨이 같은 음식을 가리킨다) |

`stats.json`의 `correction` 절은 다음과 같다. 평가셋 `stats.json`에는 같은 승인 쌍 버전·입력 SHA, test 행 수, 클래스별 행 수,
test 분할의 사유별 제외 수가 있다.

- `dataset_version`, `input_sha256`: 승인 쌍 데이터셋의 값. 학습 run 태그 `correction_dataset_version`·`correction_input_sha256`이 된다
- `correction_split`: 승인 쌍 데이터셋 `stats.json`의 `split.inherited_from_sha256`·`inherited_photos`·`new_photos`.
  평가셋 `stats.json`에도 같은 값이 있다. `inherited_from_sha256`이 null이면 분할을 새로 정한 버전이다
- `inputs`: 기준 `labels.csv`, 승인 쌍 `labels.csv`, 기준 모델 `classes.json`, 대응표의 SHA-256
- `rows_added`(분할별 더한 행 수), `eval_rows`(평가셋 행 수), `excluded_rows`(사유·분할별 제외 행 수)
- `mapping_summary`(대응·사유별 클래스 수), `mapping`(승인 쌍 클래스별 이름, 모델 코드, 사유, 후보 코드, 분할별 행 수)

첫 버전 뒤의 승인 쌍 데이터셋은 모두 직전 버전의 `split.json`을 `--inherit-split`으로 주어 만든다. 분할을 새로 정하면 이전 버전에서
train이던 사진이 평가셋에 들어갈 수 있다. 이전 버전으로 이어 학습한 현재 모델은 그 사진을 이미 봤으므로 비교 수치가 부푼다.
합치기는 이 조건을 막지 않고 `correction_split`에 기록만 한다. 그래서 두 번째 버전부터는 `inherited_from_sha256`이 null이 아닌지 확인한다.

학습과 비교는 `ml/training/README.md` "승인 쌍 이어 학습"과 `ml/evaluation/README.md` "승인 쌍 평가셋 비교"에 있다.

검증: `python -m pytest ml/datasets/tests/test_correction_compose.py -q`(합성 입력. 심볼릭 링크를 만들 수 없으면 복사로 대신 확인한다).

## 74번 전체와 71564번 통합 빌드 (`aihub_union_build.py`, S15P31E101-234)

74번 TRAIN·VAL 전체(약 72만 장)와 71564번 TRAIN·VAL(음료 제외 약 20만 장)을 한 클래스 체계(1,017종)로 합친다.
74 원천데이터 폴더에는 양추정 이미지 zip도 있으므로 음식분류 zip만 고른다(TRAIN 50개, VAL 7개).
71564 TS는 분할 zip(`TS.z01`~`TS.zip`)이라 Python으로 열 수 없다. 그래서 먼저 `7z x TS.zip`, `7z x VS.zip`으로 푼 디렉터리를 넘긴다.

```bash
python ml/datasets/aihub_union_build.py \
    --aihub74-images "<74>/1.Training/원천데이터/*음식분류_이미지_TRAIN*.zip" "<74>/2.Validation/원천데이터/[0-9]*.zip" \
    --aihub74-train-labels "<74>/1.Training/라벨링데이터/음식분류/음식분류_라벨링_TRAIN_1223_add.zip" \
    --aihub74-val-labels "<74>/2.Validation/라벨링데이터/음식분류_라벨링_VAL_1223_add.zip" \
    --aihub74-v3 <datasets>/aihub74-val-v3 \
    --aihub71564-dir <71564 TS·VS를 푼 디렉터리> \
    --aihub71564-labels <71564>/TL.zip <71564>/VL.zip \
    --out <datasets>/aihub-union-v1
```

74번 원본 ZIP에 중첩·분할 압축이 있거나 이미 추출·검증을 마쳤다면 `--aihub74-images` 대신
`--aihub74-extracted`에 이미지 디렉터리를 여러 개 넘길 수 있다. 이 옵션은 JPG·JPEG·PNG를 모두 읽는다.
같은 파일 이름(확장자 제외)이 두 번 있으면 중단한다. 원본은 출력 디렉터리로 복사하지 않는다.
`labels.csv.raw_path`가 기존 파일을 가리킨다. 따라서 빌드 후에도 입력 디렉터리를 유지한다.

```bash
python ml/datasets/aihub_union_build.py \
    --aihub74-extracted <datasets>/aihub-union-v1/raw74 \
        <datasets>/aihub-union-v1/raw74-supplement \
        <datasets>/aihub-union-v1/raw74-recovered \
        <datasets>/aihub74-val-images \
    --aihub74-train-labels <74>/1.Training/라벨링데이터/음식분류/음식분류_라벨링_TRAIN_1223_add.zip \
    --aihub74-val-labels <74>/2.Validation/라벨링데이터/음식분류_라벨링_VAL_1223_add.zip \
    --aihub74-v3 <datasets>/aihub74-val-v3 \
    --aihub71564-dir <datasets>/aihub71564-extracted \
    --aihub71564-labels <71564>/TL.zip <71564>/VL.zip \
    --out <datasets>/aihub-union-build-v1
```

기존 `aihub-union-v1`에는 추출본이 있으므로 출력은 새 경로를 지정한다. 검증 중 확인된 74번
원본 이미지 9장의 디코딩 오류는 `stats.json.error_count`와 `errors`에 남는다. 이 9장은 학습 행에서 제외된다.

- 대응표 [`aihub71564_mapping.csv`](aihub71564_mapping.csv)(`code,name,group,action,into,reason`)가 71564 메뉴 800개의 처리를 정한다.
  - `merge74`(76)는 74 클래스로 합친다.
  - `merge71564`(3, 크림 계열 떡볶이)는 다른 71564 메뉴로 합친다.
  - `own`(621)은 자기 클래스가 된다.
  - `exclude`(100, 음료)는 뺀다.

  같은 음식과 사진으로 구별되지 않는 변형만 합친다(2026-10-23 결정). 라벨에 대응표에 없는 메뉴가 있으면 중단한다.
- 74번 클래스는 v3의 `classes.json`(v2 병합 4쌍 반영 396종)을 쓴다. 원본 코드는 `aihub74_merges.csv`로 바꾼다.
- 분할: 74 VAL 세트는 v3 `split.json`을 이어받아 v3 test가 그대로 남는다. 74 TRAIN 세트는 모두 train이다.
  다만 VAL과 같은 세트 id면 VAL 분할을 따른다. 71564는 접시(메뉴 코드 + 묶음 번호) 단위로 TL·VL을 합쳐 클래스별 80/10/10으로 나눈다.
- 모든 사진에 EXIF 방향을 적용한다. 두 데이터셋 모두 상자는 정방향 좌표다(71564 VS 표본 400장 중 49.5%가 EXIF 6, 그림으로 확인).
  라벨 크기가 정방향 크기와 다르면 그 사진을 빼고 `stats.json.excluded`에 출처별로 센다. 라벨에 크기가 없으면 정방향으로 본다.
- `classes.json`은 74 필드에 `source`(aihub74 | aihub71564)와 `merged_from`을 더한다. 71564 영양은 라벨의 메뉴별 최빈값이다. 값은 1인분 기준이다.
  라벨 필드는 e→kcal, cal→carb_g, sug→sugar_g, na→sodium_mg, total_tfa→trans_fat_g 등으로 옮긴다. -99는 비운다. 서빙은 영양을 읽지 않는다.
  클래스 이름이 겹치면 서빙이 거부하므로 빌드에서 중단한다.
- `labels.csv`는 v3 열에 `source`를 더한다. `stats.json.preprocessing.exif_transpose`가 true이므로 학습 설정도 `exif_transpose: true`여야 한다.
- 재실행: `BUILDING` 표시가 있으면 74 zip 해제와 작업본을 이어서 만든다. `stats.json`이 있는 완성 출력과 관계없는 파일이 있는 경로는 거부한다.

### 빌드 결과 `aihub-union-build-v1` (S15P31E101-243)

GPU 서버에서 위 추출본 입력 명령으로 만들었다. 코드는 main `8180b46`이고, Pillow는 13.0.0(`ml/requirements.txt`는 12.3.0)이다. 빌드에는 828초 걸렸다.

| 항목 | 값 |
| --- | --- |
| 클래스 | 1,017 (74 396, 71564 621). 이름 중복 없음 |
| 사진 | 920,573 (74 719,988, 71564 200,585) |
| 분할 | train 852,345 / val 34,546 / test 33,682. 71564는 20,560 / 19,710이 val / test |
| v3 test 유지 | v3 세트 76,159개의 분할이 하나도 바뀌지 않았고 test 7,617세트(13,972장)가 그대로 test다 |
| 분할 누수 | 두 분할 이상에 걸친 세트·접시 id 0 |
| 제외 | 71564 라벨 크기가 정방향 크기와 다른 5장 |
| 오류 | 12장. 원본 손상(truncated) 9장, EXIF NaN 3장 |
| test 15장 미만 | 23클래스, 모두 71564 빵·디저트(`B11`·`B12`) |

- EXIF NaN 3장(`01_011_01011001_160403701253165_0` 등)은 정상 이미지다. EXIF 안의 분수 값이 NaN이어서
  `ImageOps.exif_transpose`가 EXIF를 다시 쓰다가 `ValueError`를 낸다. Pillow 12.3.0에서도 같다.
- 시각 검수: 출처마다 서로 다른 클래스에서 100장씩, 모두 200장에 상자를 그려 봤다. 방향 오류와 상자 위치 어긋남은 0장이다.
  74 1장(`06012009`)은 음식 상자가 음식의 일부만 덮는다.
- 71564의 음식 상자는 음식만이 아니라 그릇이나 포장 용기 전체를 감싼다. dish 상자는 없다. 그래서 상자로 자른 71564 사진은
  74보다 배경을 넓게 포함한다. 학습 크롭 정책(S15P31E101-235)에서 이 차이를 고려한다.

## 누수 없는 분할 v2 (`aihub_fingerprints.py`, `aihub_split_v2.py`, S15P31E101-432)

`aihub-union-build-v1`의 분할에는 분할 간 동일 사진 923그룹이 남아 있다(A02). 그래서 G2 승인에 따라 전체를 다시 배정한
`aihub-union-split-v2`를 만든다. 이전 `split.json`을 이어받는 규칙의 유일한 예외다. 기존 `split.json`과 그 test 결과는
역사로 보존하고 고치지 않는다. 근거와 결정은 `plans/S15P31E101-432.md`(미커밋)에 있다. 두 스크립트는 `ml/guard`를 쓴다.

1. 원본 지문을 봉인 식(`guard.fingerprint`)으로 다시 계산한다. 예전 지문은 작업본으로 계산해 D6·개발 지문과 기준이 다르다.
   GPU를 쓰지 않는다. 조각별로 원장에 적으므로 끊겨도 같은 실행 ID와 같은 조각 수로 이어서 돈다. 입력이나 조각 수가
   다르면 코드 8로 거부한다. 원본이 없거나 읽을 권한이 없으면 코드 2로 멈추고, 손상 등 오류 행이 0.1%를 넘으면 합치지
   않는다. Pillow는 규칙 핀(12.3.0)과 같아야 한다.

   ```bash
   cd ml
   CUDA_VISIBLE_DEVICES="" python -m datasets.aihub_fingerprints --ledger <원장> --run-id <ID> \
       compute --dataset <datasets>/aihub-union-build-v1 --labels-sha <SHA> --split-sha <SHA> --out <출력 폴더>
   python -m datasets.aihub_fingerprints --ledger <원장> --run-id <ID> diff --old <예전 지문> --new <새 지문> \
       --exact-groups <exact_groups.json> --old-pairs <dhash_radius4_pairs.json> --dev <개발 지문> --d6 <D6 추출본> \
       --known-near <resolution> --crosscheck <d6_crosscheck.json> --crosscheck <d6b_crosscheck.json> --out <차이 보고>
   ```

2. 후보 manifest를 만든다. 입력 SHA는 `--pins`(키 `fingerprints, labels_csv, split_json, exact_groups, quarantine`)와 대조한다.
   지문 파일은 같은 원장의 `fp_recompute` 합본 출력이어야 한다. 예전 격리 행과 예전 동일 그룹 멤버가 `(source, stem)`으로
   labels.csv 멤버에 하나라도 대응하지 않으면 거부한다(코드 2).

   ```bash
   python -m datasets.aihub_split_v2 --ledger <원장> --run-id <ID> build --pins <pins.json> \
       --fingerprints <새 지문> --dataset <datasets>/aihub-union-build-v1 --exact-groups <exact_groups.json> \
       --quarantine <quarantine_manifest.jsonl> --out <출력 폴더>
   ```

3. 차단기(`python -m guard.blocklist`)에 후보를 넣고, 그 제거 뒤 manifest를 다시 넣어 제거 수 0을 확인한다(`guard/README.md` 동결 순서).
4. `python -m datasets.aihub_split_v2 ... freeze --manifest <1회차 제거 뒤 manifest> --block-result <2회차 결과>
   --dataset <datasets>/aihub-union-build-v1 --out <동결 기록> --approval-text-file <승인 원문> --approval-ref <위치>`로
   동결 기록을 쓴다. 원장에 `split_build` 후보 → 1회차 → 2회차(제거 수 0) 사슬이 없으면 거부하고(코드 4), 입력과 생성기는
   그 `split_build` 행에서 가져온다. 동결 대상의 val·test 멤버가 모두 구 test인지 다시 본다. S1 중단 조건(규칙
   `stops.S1`의 `min_val_images`, `min_clean_half_images`)에 미달하면 쓰지 않는다. 동결 뒤 바꾸면 새 버전 번호를 쓴다.

배정 규칙은 다음과 같다.

- 노드는 74번 세트 id, 71564번 접시 id다. 원본 SHA 동일, 정방향 픽셀 동일, 예전 동일 그룹으로 이은 묶음을 한 분할에 둔다.
  근접 후보(dHash 거리 4 이하)는 묶음을 합치지 않는다. 묶음 ID는 멤버 중 최소 `source|set_id`다.
- 구 train·val 사진이 하나라도 있는 묶음은 v2 train이다. 출발 가중치가 학습했거나 선택에 쓴 사진을 평가에 넣지 않기 위해서다.
- 멤버 전체가 구 test인 묶음 가운데, 예전 격리 목록에 있거나 새 지문으로 다른 분할 사진과 거리 4 이하인 묶음은 v2에서 뺀다.
  남은 묶음은 클래스별 `sha1(묶음 ID)` 순으로 val과 test에 번갈아 둔다. 서로 근접한 평가 묶음은 같은 분할에 둔다.
- v2 test의 74번 사진이 깨끗한 공통 test다. 묶음 필드 `eval_half`가 진단(`diagnosis`)과 게이트(`gate`) 절반을 나눈다.
- 같은 사진에 다른 코드가 붙은 묶음은 모든 분할에서 빼고 `w03_review_queue.jsonl`에 남긴다. 묶음 안 동일 사본은
  stem이 가장 작은 한 장만 남기고 `dropped_members.jsonl`에 적는다. 지문 계산에 실패한 묶음도 뺀다.
- 구 배정이 없는 신규 클래스 자료는 `assign_new_classes`로 클래스별 80/10/10을 따로 배정한다. 새 분할 버전에서 쓴다.

검증: `python -m pytest ml/datasets/tests -q`(합성 입력).

## D5 새 촬영 자료 (`d5_capture.py`, S15P31E101-436)

1,017코드에 없는 신규 음식(1군, `docs/ml/vision-supported-foods.md` 3.3)은 AI Hub에 자료가 없어 팀이 직접 찍는다(D5).
권리 근거는 촬영자 동의뿐이다. 그래서 동의 기록이 없거나 철회된 촬영자의 세션과 사진은 받지 않는다.
규칙은 이 절과 `d5_capture.py` 머리말에 있고, 1군 목록은 `docs/ml/vision-supported-foods.md` 3.3이다.
이 도구는 `ml/guard`를 소비만 한다.

| 입력(git 밖) | 내용 |
| --- | --- |
| 동의 문구 파일 | 사용자가 승인한 문구. 동의 행의 `text_sha256`이 이 파일의 SHA와 같아야 한다 |
| `d5_consent.jsonl` | 촬영자 가명 ID(`P01` 형식)별 동의 행. 실명 대응표는 이 파일에 넣지 않는다 |
| `d5_sessions.jsonl` | 세션 선언. 추가만 하고 고치지 않는다 |
| `d5_review.jsonl` | L2 검수(`stem`, `reviewer`, `name_ok`, `privacy_flag`). 검수자는 촬영자와 달라야 한다 |

```bash
cd ml
python -m datasets.d5_capture --sessions <d5_sessions.jsonl> --consent <d5_consent.jsonl> --consent-text <문구> \
    declare --session-id S001 --role train --target-name 사과 --photographer P01 --consent-id C1 \
    --place-kind store --captured-date 2026-11-05
python -m datasets.d5_capture ... ingest --session-id S001 --out <D5 루트> <사진...>
python -m datasets.d5_capture ... build --photos <D5 루트>/photos.jsonl --review <d5_review.jsonl> --out <출력 폴더> \
    [--version d5-v2 --previous <동결된 이전 D5 manifest>]
```

수집 절차(Q-436-4):

1. 촬영자는 휴대폰의 **원본 파일(EXIF 포함)**을 그대로 `ingest`에 넣는다. 메신저로 옮긴 사진은 EXIF 촬영 시각이 지워져 선언 전
   촬영 검사를 할 수 없다. 이런 사진 수는 통계 `exif_unchecked`에 세션·이름별로 남는다.
2. `ingest`가 끝나면 원본 파일을 지운다. 원본에는 위치(GPS)와 기기 정보가 있으므로 공유 폴더나 GPU 서버로 옮기지 않는다.
   서버에는 `ingest`가 만든 `images/`와 `photos.jsonl`만 올린다.

- 구획은 `train`(1군 이름 하나의 근접 사진)과 `dev`(식판 전체 사진, 학습 금지)다. `final_test`는 G3 동결 뒤 별도 명세로
  찍으므로 선언을 거부한다. 같은 세션 ID를 다시 선언하거나 촬영일이 선언일보다 이르면 거부한다.
- `cafeteria` 세션은 운영 측 허락 기록(`--place-permission-ref`)이 있어야 선언된다.
- `ingest`는 EXIF 방향을 적용한 뒤 EXIF·XMP·ICC를 모두 지운 사본을 `images/d5_<세션 ID>_<순번>.jpg`(품질 95)로 쓴다.
  EXIF 촬영 시각이 있으면 날짜가 세션 촬영일과 같고 시각이 선언 이후여야 한다. 하나라도 거부되면 아무 파일도 남기지 않는다.
  지문은 저장한 사본에서 `guard.fingerprint`로 계산하고, Pillow는 규칙 핀과 같아야 한다.
- `build`는 철회된 동의, 검수 없음, 이름 불일치, 사람 노출, 검수자=촬영자인 사진을 빼고 사유를 `d5_excluded.jsonl`에 적는다.
  `dev` 사진이 `train` 사진(제외된 사진 포함)과 동일 SHA·정방향 픽셀 동일·dHash 거리 4 이하이면 그 `dev` 세션 전체를 뺀다. `train` 세션끼리
  걸리면 한 묶음으로 합치고, 대상 이름이 다르면 라벨 충돌로 묶음을 뺀다. 묶음 ID는 `d5|<최소 세션 ID>`다.
- `train` 묶음은 `aihub_split_v2.assign_new_classes`로 클래스별 80/10/10을 배정한다. 분할 v2의 배정은 읽지도 바꾸지도 않는다.
- 다음 D5 버전은 `--previous`로 동결된 이전 D5 manifest를 받는다. 이전 멤버가 있는 묶음은 이전 분할을 그대로 쓰고, 새 묶음만
  배정한다. 묶음 수가 바뀌면 순위 경계가 움직여 이전 val·test 사진이 train으로 옮겨질 수 있기 때문이다. 이전 분할이 다른 묶음끼리
  새로 합쳐지면 그 묶음을 사유 `previous_split_conflict`로 뺀다. `--version`은 이전 버전보다 커야 한다.
- 출력은 차단기 입력 형식의 후보 manifest, `dev` manifest(h용), 최종 test 대조용 `train`·`dev` 지문 목록(제외된 사진 포함),
  통계, 제외 목록이다. 통계에는 이름별 장수, val 표본 부족, S7 50장 미만 이름의 j 이관 목록(0장인 1군 이름 포함),
  `exif_unchecked`, 입력 SHA가 있다. 이미 있는 출력은 거부한다.
- 다음 단계는 후보 manifest를 차단기에 두 번 넣는 것이다(`guard/README.md` 동결 순서). 동결 기록과 학습 데이터셋 구성은
  분할 v2 동결(S15P31E101-432)과 v2 → `labels.csv` 변환기(S15P31E101-434) 뒤에 더한다.

검증: `python -m pytest ml/datasets/tests/test_d5_capture.py -q`(합성 사진).

## AI Hub 242 신규 클래스 합본 (`aihub242_build.py`, S15P31E101-436)

AI Hub 242 "건강관리를 위한 음식 이미지"에서 1,017코드에 없는 신규 음식 사진을 가져와 분할 v2에 더한다(S7, W09-b).
가져올 폴더는 `aihub242_mapping.csv`의 `adopt` 행이다. 결정은 폴더마다 표본 10장을 사람이 보고 정했고, 이유는 `reason` 열에 있다.
지금 채택은 달걀후라이 → 계란후라이(`N00001`), 양상추샐러드·상추샐러드 → 그린샐러드(`N00002`), 사과(`N00003`)다.
신규 코드는 `N` + 5자리 순번이고 이름 가나다순으로 붙인다(436 Q-436-7 A). 기존 클래스 이름과 같은 신규 이름은 거부한다.

| 단계 | 하는 일 |
| --- | --- |
| `extract` | zip에서 채택 폴더의 jpg를 꺼내 원본 지문(봉인 식)과 작업본(EXIF 정방향, 긴 변 1024, JPEG 90, union과 같음)을 만든다. zip 안 이름은 UTF-8 표시가 없으면 CP949로 다시 디코드한다 |
| `build` | 242 묶음(같은 SHA·정방향 픽셀·dHash 거리 4 이하)을 만든다. 클래스가 섞인 묶음, union 사진(분할 v2 전체, 평가 분할 포함)과 근접한 묶음, D5 학습 가능 지문과 근접한 묶음을 뺀다. 남은 묶음은 `assign_new_classes`로 클래스별 80/10/10을 받는다. train이 S7 하한(규칙 `stops.S7`) 미만인 이름은 뺀다. 분할 v2 동결 manifest의 묶음을 그대로 두고 242 묶음을 더한 후보 manifest를 쓴다 |
| `freeze` | 원장에서 build → 차단 1회차 → 2회차(제거 0) 사슬을 확인한다. 차단에서 v2 묶음이 하나라도 빠졌으면 거부한다(코드 5) |
| `compose` | 동결 manifest → 학습 데이터셋(`labels.csv`·`classes.json`·`stats.json`)과 사진 루트 `root/work1024/<코드>`(심볼릭 링크)를 만든다. test 묶음은 쓰지 않는다. 동결에서 빠진 이름은 `to_j`에 남긴다 |

242 행에는 상자가 없어 전체 사진으로 학습·평가한다. 242에는 촬영 회차 정보가 없어서, 지문으로 묶이지 않은 같은 회차 사진이
train과 val로 갈라질 수 있다. 그래서 신규 클래스 val 성능은 실제보다 높게 나올 수 있다.

```bash
cd ml
python -m datasets.aihub242_build --ledger <원장> --run-id <ID> extract --zips-dir <242 zip 폴더> \
  --existing-classes <union classes.json> --out <추출 폴더> --workers 8
python -m datasets.aihub242_build --ledger <원장> --run-id <ID> build --rows <추출 폴더>/rows.jsonl --rows-sha <SHA> \
  --v2-freeze datasets/splits/aihub-union-split-v2.freeze.json --v2-freeze-sha <SHA> --v2-manifest <v2 동결 manifest> \
  --union-fingerprints <union_fingerprints_seal_v1.jsonl> --out <build 폴더>
python -m guard.blocklist --manifest <build 폴더>/candidate.json ... --out block1.json --out-manifest m1.json  # 두 번
python -m datasets.aihub242_build --ledger <원장> --run-id <ID> freeze --manifest m1.json --block-result block2.json \
  --v2-freeze datasets/splits/aihub-union-split-v2.freeze.json --out <동결 기록> --approval-text-file <원문> --approval-ref <위치>
python -m datasets.aihub242_build --ledger <원장> --run-id <ID> compose --freeze <동결 기록> --freeze-sha <SHA> \
  --manifest m1.json --union-dir <union 빌드> --aihub242-dir <추출 폴더> --out <데이터셋 폴더>
```

동결 결과 `aihub-union-split-v2+aihub242-v1`(2026-11-10, `splits/aihub-union-split-v2-aihub242-v1.freeze.json`)는 다음과 같다.
242 21,618장 중 union 근접 360묶음과 클래스 섞임 9묶음(1,311장)을 build가 뺐고, D6 지문과 같은 2묶음을 차단기가 뺐다.
v2 묶음 426,781개는 그대로다. 신규 train·val·test는 N00001 4,573·566·571, N00002 6,190·774·777, N00003 5,445·699·710장이다.

## EXIF 방향 교정 v3 (S15P31E101-184)

```bash
python ml/datasets/aihub74_orient.py --base C:/aihub/datasets/aihub74-val-v2 --labels "<원본 XML zip>" --out C:/aihub/datasets/aihub74-val-v3 --workers 4
```

원본에 EXIF 방향을 먼저 반영하고 원본 XML에서 상자를 다시 계산한다. 기존 CSV의 잘린 상자는 재사용하지 않는다.
클래스와 분할 파일은 바이트 단위로 복사한다. 원본 파일은 공유한다. XML 크기가 없으면 정방향 이미지 크기를 사용하고 건수를 기록한다.
XML 크기가 정방향 이미지와 다르면 중단한다. 기존 출력 디렉터리는 거부한다. 중단된 출력에는 `BUILDING` 표시가 남는다.
검증: `python -m pytest ml/datasets/tests -q`.

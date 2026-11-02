# datasets — 데이터셋 빌드

학습용 데이터셋을 만든다. 1회전은 공개 데이터셋(AI Hub 74번, 이어서 71564번 통합)으로 돌린다(S15P31E101-84).
2회전부터는 관리자 웹에서 **승인된 수정 데이터**(예측 vs 수정)를 같은 출력 형식으로 합류시킨다.

- 수정 데이터 입력: Spring 업무 DB의 `meal_prediction`·`meal_correction`·`correction_review`(승인분). **읽기 전용** 계정으로 접근한다(미구현).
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

할 일: 승인 수정 데이터 빌드(DB 읽기), 71564번 실중량 전처리(S15P31E101-89).

## 74번 전체와 71564번 통합 빌드 (`aihub_union_build.py`, S15P31E101-234)

74번 TRAIN·VAL 전체(약 72만 장)와 71564번 TRAIN·VAL(음료 제외 약 20만 장)을 한 클래스 체계(1,017종)로 합친다.
71564 TS는 분할 zip(`TS.z01`~`TS.zip`)이라 Python으로 열 수 없다. 그래서 먼저 `7z x TS.zip`, `7z x VS.zip`으로 푼 디렉터리를 넘긴다.

```bash
python ml/datasets/aihub_union_build.py \
    --aihub74-images "<74>/1.Training/원천데이터/*.zip" "<74>/2.Validation/원천데이터/*.zip" \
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

## EXIF 방향 교정 v3 (S15P31E101-184)

```bash
python ml/datasets/aihub74_orient.py --base C:/aihub/datasets/aihub74-val-v2 --labels "<원본 XML zip>" --out C:/aihub/datasets/aihub74-val-v3 --workers 4
```

원본에 EXIF 방향을 먼저 반영하고 원본 XML에서 상자를 다시 계산한다. 기존 CSV의 잘린 상자는 재사용하지 않는다.
클래스와 분할 파일은 바이트 단위로 복사한다. 원본 파일은 공유한다. XML 크기가 없으면 정방향 이미지 크기를 사용하고 건수를 기록한다.
XML 크기가 정방향 이미지와 다르면 중단한다. 기존 출력 디렉터리는 거부한다. 중단된 출력에는 `BUILDING` 표시가 남는다.
검증: `python -m pytest ml/datasets/tests -q`.

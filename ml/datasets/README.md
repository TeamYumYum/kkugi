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

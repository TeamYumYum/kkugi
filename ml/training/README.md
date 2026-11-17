# training — 학습

사전학습 모델 fine-tune 스크립트를 둔다(plan.md 8장: 소규모 데이터셋으로 1회전). 베이스 모델은 timm의 ImageNet 사전학습
분류기(ConvNeXt-Tiny 또는 EfficientNet-B0)다. 모델·해상도는 첫 실험으로 정한다(S15P31E101-84·86).

- 입력: `ml/datasets/aihub74_build.py`가 만든 데이터셋 폴더(`labels.csv`, `work1024/`, `classes.json`).
- 기록: `MLFLOW_TRACKING_URI`가 있으면 experiment `vision-classifier`에 하이퍼파라미터·epoch 지표·아티팩트를 남긴다. 없으면 로컬 `result.json`만 남긴다.
- 외부 Vision API를 쓰더라도 "예측 vs 수정" 적재와 평가 루프는 같게 유지한다(ADR-11).

## 분류기 학습 (`train_classifier.py`)

```bash
python ml/training/train_classifier.py --config ml/training/configs/convnext_t_384.yaml --out C:/aihub/runs
python ml/training/train_classifier.py --config ml/training/configs/exp50_convnext_t_224.yaml --out C:/aihub/runs --set epochs=1
```

| 설정 파일 | 용도 |
| --- | --- |
| `configs/base.yaml` | 기본값 전체를 보여 주는 참고 파일. 실행에는 쓰지 않는다. 실제 기본값의 출처는 `train_classifier.py`의 `DEFAULTS`다 |
| `configs/exp50_*.yaml` | 첫 실험: 50 클래스 부분집합, 모델 2종 × 해상도 224·384, 5 epoch |
| `configs/convnext_t_384.yaml`, `convnext_t_384_repeat.yaml` | 400 클래스 본 학습과 재현성 확인용 재학습 |
| `configs/convnext_t_384_v2.yaml` | v2 데이터셋(같은 음식 4쌍 병합, 396 클래스)으로 본 학습과 같은 설정 재학습 |
| `configs/union_s200_*.yaml` | 통합 데이터셋 200클래스 부분집합 비교: ConvNeXt-T, ConvNeXt-B CLIP, 균형 샘플링 유무(S15P31E101-235) |

`base.yaml`이 아닌 설정 파일은 바꾼 값만 적는다.

| 산출물(`<out>/<name>/`) | 내용 |
| --- | --- |
| `best.pt` | val top-1 최고 시점의 가중치 |
| `model.onnx` | opset 17, 배치 가변, fp32. 추론 서버는 onnxruntime으로 이것만 읽는다 |
| `classes.json` | 출력 인덱스별 코드·이름·1인분 중량·영양 |
| `preprocess.json` | 서빙이 따를 값(입력 크기, 리사이즈 1.14배·중앙 크롭, bicubic, 정규화 상수, EXIF 정책)과 학습 조건의 기록(`training_crop`) |
| `result.json`, `history.json`, `config.yaml`, `train.log` | val/test top-1·top-5, 혼동 상위 20쌍, ONNX 최대 오차, epoch 기록 |

- 크롭(음식 상자 + 여백 10%, 상자가 없으면 dish, 그것도 없으면 전체)·증강·정규화는 학습 시점에 한다. v3 작업본은 빌드 단계에서 EXIF 방향을 반영한다. `exif_transpose`는 서빙 원본의 회전 정책이다. 이 값이 데이터셋 메타데이터와 다르면 중단한다.
- **test top-1은 라벨 상자로 크롭한 사진 기준**이다. 서빙은 탐지 상자가 둘 이상이면 상자 크롭을, 하나 이하이면 전체 사진을 넣는다(S15P31E101-661, [현재 서빙 구성](../README.md#현재-서빙-구성)). 그래서 실제 정확도는 이보다 낮을 수 있다. 전체 사진 기준 평가는 S15P31E101-87에서 한다. `preprocess.json`의 `training_crop`은 서빙이 적용하는 값이 아니라 학습 조건의 기록이다.
- 설정 파일과 `--set`의 키는 `DEFAULTS`에 있는 것만 받는다. 오타(`epoch: 5`)는 오류로 멈춘다.
- 학습은 bf16 자동 혼합 정밀도, channels_last, AdamW + 워밍업 + 코사인, 라벨 스무딩 0.1을 쓴다. 첫 epoch는 분류 헤드만 학습한다.
- 8GB GPU에서 ConvNeXt-T 384px 배치 32가 돈다. 메모리가 모자라면 `--set batch_size=16`을 준다.
- 정규화 평균·표준편차는 모델의 timm `pretrained_cfg` 값을 쓰고 `preprocess.json`에 남긴다. ConvNeXt-T in22k는 ImageNet 값이고,
  CLIP 계열(`*.clip_*`)은 CLIP 값이다. 서빙과 평가는 `preprocess.json`만 따르므로 고칠 것이 없다.

### GPU 서버 사용 규칙

**GPU 서버에서는 0번 GPU만 쓴다.** 1번은 우리 팀 몫이 아니다. 학습·평가·지연 측정 등 GPU를 쓰는 모든 명령 앞에
`CUDA_VISIBLE_DEVICES=0`을 붙인다. `torchrun --nproc_per_node 2`처럼 여러 GPU를 잡는 실행을 하지 않는다.
실행 후 `nvidia-smi`로 1번 GPU의 계산 작업 PID에 우리 실행의 PID가 없는지 확인한다. 1번에 다른 팀 작업이 있는 것은 정상이다.

```bash
CUDA_VISIBLE_DEVICES=0 python ml/training/train_classifier.py --config ml/training/configs/union_full_convnext_b_clip_384.yaml --out ~/runs/S15P31E101-235/full --set batch_size=128
```

2 GPU 기준으로 맞춘 설정(`batch_size: 64`)을 1장에서 같은 전체 배치로 돌리려면 위처럼 `batch_size`를 두 배로 덮어쓴다.

### 여러 GPU 분산 학습과 클래스 균형 (S15P31E101-235)

- 분산 학습 코드는 GPU를 여러 장 쓸 수 있는 환경을 위해 남겨 둔다. 지금 GPU 서버에서는 위 규칙대로 쓰지 않는다.
- `torchrun`이 `WORLD_SIZE`를 주면 DDP로 돈다. 없으면 지금까지와 같은 단일 프로세스다.
- `batch_size`는 GPU 1장 기준이다. 전체 배치는 `batch_size × GPU 수`이고 `result.json`의 `global_batch_size`에 남는다.
- 평가·`best.pt` 저장·ONNX·MLflow는 rank 0만 한다. 다른 rank는 그동안 barrier에서 기다린다.
- `class_balance_power`(0-1)는 표본 가중치 `1 / 클래스 장수^power`로 복원 추출한다. 0은 자연 분포(기본값, 기존과 같음),
  1은 클래스 균등이다. 통합 데이터셋은 74 클래스가 약 1,750장, 71564 클래스가 약 260장이라 0.5로 차이를 줄인다.
  epoch마다 `seed + epoch`로 같은 순서를 만들고 rank끼리 나눠 가진다. 그래서 재실행해도 같다.
- CPU 전용 환경은 `ml/requirements.txt`의 `--extra-index-url` 줄 없이 설치하면 CPU 빌드 torch가 설치된다.

### 통합 데이터셋 학습 결과 (S15P31E101-235, 2026-10-26)

데이터셋은 `aihub-union-build-v1`(1,017클래스, train 852,345 / val 34,546 / test 33,682장)이다. 모든 학습은 384px·6 epoch·클래스 균형 0.5·전체 배치 128이다.

**200클래스 부분집합 비교**(6 epoch, test top-1, 74 2,751장 · 71564 3,930장)로 전체 학습 조합을 골랐다.

| 모델 | 상자 크롭 합계 | 전체 사진 74 | 전체 사진 71564 | 전체 사진 합계 | 학습 |
| --- | --- | --- | --- | --- | --- |
| ConvNeXt-T in22k, 균형 0.5 | 0.9243 | 0.9527 | 0.8476 | 0.8909 | 12.8분 |
| ConvNeXt-B CLIP, 균형 0.5 | 0.9292 | 0.9349 | 0.8768 | 0.9008 | 20.0분 |
| ConvNeXt-B CLIP, 균형 없음 | 0.9244 | 0.9437 | 0.8697 | 0.9002 | 20.0분 |

균형 0.5는 합계를 유지하면서 71564를 올려 전체 학습에 쓴다. B는 T보다 정확하다. 하지만 앱 서버 지연 예산을 넘으므로(아래) 둘 다 학습했다.

**전체 1,017클래스 학습**(설정 `union_full_convnext_t_384.yaml`, `union_full_convnext_b_clip_384.yaml`)

| 모델 | val top-1 | test top-1 (상자) | test top-5 (상자) | 학습 |
| --- | --- | --- | --- | --- |
| ConvNeXt-T 384 | 0.8406 | 0.8436 | 0.9629 | 51분 (GPU 2장) |
| ConvNeXt-B CLIP 384 | 0.8486 | 0.8566 | 0.9649 | 172분 (GPU 0번 1장, `batch_size=128`) |

**기존 모델과 비교**(통합 test, top-1). 통합 test의 74 출처 13,972장은 v3 test와 같은 사진이다(통합 빌드가 v3 `split.json`을 이어받음).
v2·v3는 자기 396클래스에 속하는 행만 채점한다. 통합 모델은 1,017클래스 중에서 고른다.

| 모델 | v3 test 상자 | v3 test 전체 사진 | 71564 전체 사진 | 통합 test 전체 사진 | 앱 서버 p95 |
| --- | --- | --- | --- | --- | --- |
| v2 (396종) | 0.8679 | 0.8419 | 0.3144 (2,080장) | — | — |
| v3 (396종, 현재 기준) | 0.8711 | 0.8425 | 0.3207 (2,080장) | — | — |
| 통합 T fp32 | 0.9197 | 0.8644 | 0.7394 | 0.7912 | 0.37초 |
| 통합 T int8 | 0.9195 | 0.8634 | 0.7369 | 0.7894 | 0.31초 |
| 통합 B CLIP fp32 | 0.9251 | 0.8691 | 0.7702 | 0.8112 | 1.39초 |
| 통합 B CLIP int8 | 0.9249 | 0.8654 | 0.7685 | 0.8087 | 0.96초 |

- int8은 MatMul만 양자화한 동적 int8이다. 전체 사진 기준 정확도 손실은 T 0.18%p, B 0.25%p다.
- 통합 T는 fp32·int8 모두 v3 test 전체 사진에서 v3보다 2%p 넘게 높다. 지연 예산(p95 1초)에도 여유가 있다.
- 통합 B int8은 통합 test 전체 사진에서 T보다 약 2%p 높다. 지연도 예산 안이지만 p95가 0.96초여서 여유가 거의 없다.
  운영 부하가 겹치면 예산을 넘을 수 있다. 그래서 서빙 모델은 이 차이를 보고 정한다.
- 데이터 서버 MLflow 실험 `vision-classifier`에 T·B를 run으로 기록했다(2026-10-27). run에는 `model/`(fp32)과 `model_int8/`,
  위 표의 서빙 조건 정확도·앱 서버 지연·아래 웰스토리 지표가 함께 있다.
- 서빙 모델은 통합 T fp32로 정했다(2026-10-28). 지연에 여유가 있고, 후보를 보여 주는 흐름에서는 B와 차이가 작기 때문이다.
  `gate.py`를 거친 뒤(첫 등록이라 통과) `register.py --run-id`로 `nyamnyam-vision` v1을 Staging에 등록했다.
  사람 승인 뒤에는 Production으로 올렸다(2026-10-29, 버전 태그 `approved_by`). MLflow 3 화면에는 Stage 전환 메뉴가 없어 승격은 MLflow API로 했다.
  ai 서버는 재시작 때 이 버전을 받았다(`/ai/health` `vision_model.version` 1).
  앱 서버 안에서 `/ai/vision`에 사진을 보내 200 응답과 후보를 확인했다(약 0.4초).
- 이 v1은 2026-11-12에 v2(ConvNeXt-B CLIP 1,020클래스 INT8, 아래 W09-b 절)로 교체되어 Archived가 되었다. 지금 서빙 모델은 [현재 서빙 구성](../README.md#현재-서빙-구성)에 있다.
  원본 아티팩트는 GPU 서버 `~/runs/S15P31E101-235/full/`에 있다.

**웰스토리 식당 사진 평가**(2026-10-27). 실제 서빙 사진에 가까운 조건을 보려고 웰스토리+ API로 한 식당의 6개월(2026-04-27 ~ 10-27) 메뉴 사진을
모았다. 같은 사진과 대표 사진을 빼면 1,530장이 남는다.
그중 추가배식대(반찬·죽)를 빼고 메뉴명이 클래스에 대응되는 860장을 골랐다. 이 860장을 대표 메뉴 하나로 채점했다.
메뉴명과 클래스의 대응표는 모델 예측을 보기 전에 메뉴명만 보고 만들었다(설렁탕 → 곰탕처럼 같은 음식 종류면 대응). 사진과 대응표는 저장소에 넣지 않는다.

| 모델 | 전체 사진 top-1 | 전체 사진 top-5 | 가장 큰 접시 top-1 | 가장 큰 접시 top-5 | 접시별 top-3 중 정답 |
| --- | --- | --- | --- | --- | --- |
| v3 | 0.097 | 0.197 | 0.192 | 0.335 | 0.395 |
| 통합 T fp32 | 0.112 | 0.245 | 0.229 | 0.412 | 0.508 |
| 통합 T int8 | 0.109 | 0.244 | 0.223 | 0.409 | 0.495 |
| 통합 B CLIP fp32 | 0.136 | 0.272 | 0.258 | 0.451 | 0.495 |
| 통합 B CLIP int8 | 0.131 | 0.265 | 0.259 | 0.440 | 0.498 |

- 접시 위치는 공개 검출 모델 OWLv2(평가 전용)로 찾았다. 상자마다 학습과 같은 여백으로 잘라 분류했다. 사진 한 장에 평균 8개 안팎이 잡힌다.
- 식판 사진을 그대로 넣으면 어느 모델이든 top-1이 10% 안팎이다. 반찬이 여럿이라 분류기가 대표 메뉴를 고르지 못한다.
  접시를 잘라 넣으면 top-1이 두 배 이상 오른다.
  그래서 식당 사진을 받으려면 접시를 검출하고, 접시별로 분류하고, 후보를 확인하는 흐름이 필요하다.
- 통합 모델은 모든 조건에서 v3보다 높다. 답 하나를 낼 때는 B가 T보다 약 3%p 높다. 하지만 접시별 후보를 넓히면 차이가 1%p 안팎으로 줄어든다.

검증: `python -m pytest ml/training -q` (GPU·사전학습 가중치 없이 합성 데이터와 작은 모델로 돈다).

### 탐지 크롭 보완 학습 W09-a (S15P31E101-434)

통합 B CLIP FP(B8의 원본)에서 출발해, OWLv2 탐지 상자 크롭을 섞어 미세조정한다. 근거와 단계·중단 조건은
`plans/S15P31E101-434.md`(상위 `plans/S15P31E101-427.md` 2.5·2.8)에 있다. 도구는 `ml/`에서 `python -m training.w09a.<모듈>`로
실행하고, 모두 커밋된 `ml/guard/g2-rules.json`을 대조한 뒤 출력과 실행 원장 행을 함께 쓴다. 규칙의 중단 조건에 걸리면 원인
분석 결과만 쓰고 종료 코드 1로 끝난다. `detect`의 자식 실패는 11이다. 둘 다 가드 거부 코드 2~10과 겹치지 않는다.

| 순서 | 모듈 | 하는 일 |
| --- | --- | --- |
| 1 | `split_v2_labels` | 분할 v2 동결 manifest → 학습용 `labels.csv`(train·val만, test 묶음은 쓰지 않는다). 동결 기록 → manifest → union `labels.csv`를 SHA로 대조한다 |
| 2 | `crop_source stage` | val 전체와 train 표본 140,000장(묶음 ID SHA1 순, 묶음 단위, 정답 food 상자가 있는 사진만)을 OWLv2 입력 조각 폴더로 만들고 대상 사진 SHA를 남긴다. 사진마다 SHA를 계산하므로 jrun 900초 한도를 넘으면 분리 실행한다 |
| 3 | `crop_source detect` | **`guard.gpu_launch`(단계 S3) 아래에서만 실행한다.** 밖에서 드라이버만 죽이면 자식이 남는다. 실행 환경은 `ml/detection/README.md`와 같다(overlay를 맨 앞에 둔 `PYTHONPATH`, `HF_HUB_OFFLINE=1`, `TRANSFORMERS_OFFLINE=1`, `CUDA_VISIBLE_DEVICES=0`). 자식은 커밋된 lock만 쓰므로 다른 lock 경로는 받지 않고, lock의 `batch_size_fixed`가 true가 아니면 띄우지 않는다. 조각을 (val 먼저, 이름순)으로 K=8 묶음에 돌아가며 나누고, 묶음별 장수 차이가 조각 하나보다 크면 띄우지 않는다. `stage --chunks-per-split 64`면 묶음마다 val 8·train 8조각이다. 프로세스마다 `OMP_NUM_THREADS`=192÷K이고 lock 기본 매개변수만 쓴다. 끝나면 성공한 조각의 기록을 `match`와 같이 대조해 SHA를 남긴다. 자식이 실패하면 종료 코드 11이고, `detect --only <조각>`으로 그 조각만 새 폴더에 다시 돈 뒤 `match --detect`에 두 결과를 함께 준다 |
| 4 | `crop_source match` | 실행 기록(커밋된 lock SHA, 결정성 확인, 출력 SHA, lock 매개변수 그대로·덮어쓰기 없음, 입력 사진 SHA)을 대조하고, 정답 상자와 IoU 0.5 이상인 탐지 상자를 대응시켜 `crop_source.jsonl`을 쓴다. train 대응률이 규칙 `stops.S3` 미만이면 멈춘다 |
| 5 | `train_classifier.py` | 팔 설정 `configs/w09a_*.yaml`로 학습한다(`guard.gpu_launch`, 단계 S4) |
| 6 | `eval_v2val` | v2 val의 정답 크롭·탐지 크롭 Top1·Top5와 기존396 Top1. val 사진만 연다. `--precision`은 그래프(동적 int8 연산 유무)와 대조하고, 원장 단계 이름은 `--stage`로 준다. A0이 아닌 팔은 `--train-result`로 학습 결과를 잇는다 |
| 7 | `arm_select arms` | 규칙 `selection`으로 팔을 고른다. 모든 평가의 val 라벨·크롭 원천 SHA와 분모가 같아야 한다. 멈춘 팔은 빼고, A0보다 낫지 않으면 후보 없음이다 |
| 8 | `requant quantize`·`check`, `arm_select judge` | MatMul 동적 int8(일치율은 표준정규 난수 16장으로 잰다), 양방향 FP·INT8 차이(규칙 `stops.S8`), 평가 모델·묶음 파일과 `requant.json`의 SHA 연결, B8 INT8 대비 개선 판정(`guard.judge.improvement`) |

`train_classifier.py`의 W09-a 키는 기본값이 모두 "끔"이라 기존 설정은 그대로 돈다.

- `init_checkpoint`·`init_checkpoint_sha256`·`init_classes_json`: 시작 가중치. SHA와 클래스 순서가 다르면 시작 전에 멈춘다.
- `det_crop_source`·`det_crop_source_sha256`·`det_crop_prob`: 대응 상자가 있는 train 행이 epoch마다 확률 `det_crop_prob`로
  탐지 상자 크롭을 쓴다(정답:탐지 1:1은 0.5, 3:1은 0.25). 선택은 `(seed, epoch, 행 색인)`으로 결정적이다.
- `distill_*`: v3 교사의 logit을 교사 클래스에 대응하는 학생 logit에만 KL로 건다. 교사는 자기 정규화 상수로 같은 크롭을 받는다.
  병합(`ml/datasets/aihub74_merges.csv`)으로 사라진 교사 코드는 병합 뒤 코드로 맞춘다.
- `arm_stop_permille`: 학습 전에 시작 가중치의 val top-1을 재고, epoch마다 그보다 이 천분율 넘게 낮으면 멈춘다(`result.json`의 `stopped`).
- `image_root`: 사진 폴더. 변환기 출력은 union 빌드 폴더를 가리킨다. `save_epoch_checkpoints`: epoch마다 `ckpt-e<n>.pt`와 SHA.
- test 행이 없는 데이터셋(변환기 출력)이면 test 평가를 건너뛰고 `test_top1`을 null로 남긴다.
- 시작 가중치·크롭 원천·증류 교사 중 하나라도 켜면 분할 v2 변환기 출력만 받는다. `dataset_labels_sha256`(변환기 결과의
  `labels.csv` SHA)과 맞아야 하고, `stats.json`에 `split_version`·`freeze_record_sha256`이 있어야 하며, train·val이 아닌 행이 없어야
  한다. 봉인 경로는 거부한다. 학습 시작 단계의 이런 불일치도 설정 오류처럼 종료 코드 2다.

**공유 서버 CPU 상한(2026-11-05 CPU 과점유 뒤 추가).** GPU 서버는 다른 팀과 함께 쓴다. 그래서 우리 작업 하나의 CPU 스레드
합계는 48(192코어의 4분의 1)을 넘기지 않는다.

- `eval_v2val`은 `--workers`(전처리, 기본 8)와 `--ort-threads`(onnxruntime·torch 연산, 기본 8)의 합계가
  `--cpu-budget`(기본 48)을 넘으면 거부한다. `--cpu-budget`도 48을 넘으면 거부한다. onnxruntime은 `OMP_NUM_THREADS`를
  따르지 않으므로 세션 옵션으로 스레드를 정한다.
- `crop_source detect`의 `--cpus` 기본값은 48이고, 48을 넘으면 거부한다. 자식마다 `OMP_NUM_THREADS`·`MKL_NUM_THREADS`·
  `OPENBLAS_NUM_THREADS`·`NUMEXPR_NUM_THREADS`를 같은 값으로 준다.
- 학습은 `configs/w09a_*_w12.yaml`(데이터 로더 12, `torch_threads` 8)을 쓴다. 옛 `configs/w09a_{a1,a2}_{r11,r31}.yaml`
  (데이터 로더 48)은 쓰지 않는다. W09-a 기능을 켠 학습은 `torch_threads`가 없거나, 데이터 로더 + torch 스레드 + interop 1이
  48을 넘으면 시작 전에 거부된다. 그래서 옛 설정에 경로를 주면 거부된다. 학습 `result.json`의 `runtime`에 실제 스레드 설정이 남는다.
- **모든 기동 명령**(학습, `eval_v2val`, `requant`, `crop_source`)에 `OMP_NUM_THREADS`·`MKL_NUM_THREADS`·
  `OPENBLAS_NUM_THREADS`·`NUMEXPR_NUM_THREADS`를 작게(예: 4) 준다. numpy처럼 모듈을 불러오자마자 스레드 풀을 만드는
  라이브러리가 있기 때문이다.
- CPU만 쓰는 단계도 `guard.gpu_launch` 아래에서 돌린다. 기동 전에 `cat /proc/loadavg`를 기록하고, 1분 load가 96을 넘으면 기동하지 않고 보고한다.
- 모든 도구 결과의 `runtime`에 CPU 수와 위 환경 변수가 남는다. 실행 중 감시 기준(스레드 수 대신 CPU 사용률·load)은
  가드 후속 업무 S15P31E101-537에서 정한다.

팔 설정의 학습 매개변수는 첫 실행 전에 고정했다. W09-a 팔 yaml에서는 경로·SHA·`seed`만 `--set`으로 바꿀 수 있고, 다른 키는
거부한다. SHA는 따옴표로 감싸 문자열로 준다.

2026-11-06 S4 재실행부터는 `configs/w09a_*_w12_lr1e5.yaml`을 쓴다. 이 설정은 `_w12` 설정에서 lr만 1e-4 -> 1e-5로 낮췄다.
A1-1:1(lr 1e-4)이 epoch 0 뒤 val Top1 -33‰로 팔 중단에 걸린 결과를 본 뒤의 변경이다. 팔 중단 규칙(epoch마다 10‰)은 그대로다.

```bash
export CUDA_VISIBLE_DEVICES=0 OMP_NUM_THREADS=4 MKL_NUM_THREADS=4 OPENBLAS_NUM_THREADS=4 NUMEXPR_NUM_THREADS=4
python ml/training/train_classifier.py --config ml/training/configs/w09a_a1_r11_w12.yaml --out <실행 폴더> \
    --set dataset_dir=<변환기 출력> "dataset_labels_sha256='<SHA>'" image_root=<union 폴더> \
    init_checkpoint=<best.pt> "init_checkpoint_sha256='<SHA>'" \
    init_classes_json=<B run classes.json> det_crop_source=<crop_source.jsonl> "det_crop_source_sha256='<SHA>'"
```

### 신규 클래스 헤드 확장 W09-b (S15P31E101-436)

`init_extend_classes: true`이면 시작 가중치의 클래스가 학습 클래스의 앞부분과 같아야 한다. 뒤에 붙은 신규 클래스만큼
분류 헤드를 늘리고, 기존 출력 행의 가중치·편향은 그대로 복사한다. 헤드가 아닌 텐서의 모양이 다르면 시작 전에 멈춘다.
신규 코드(`N…`)는 정렬상 기존 코드 뒤에 오므로 순서가 유지된다. 이때 팔 중단 기준과 best.pt 선택은 기존 클래스 val만으로 한다.
신규 클래스 val은 시작 가중치가 맞히지 못해 기준을 낮추기 때문이다. 전체 val은 `history.json`에 함께 남는다.

설정은 `configs/w09b_s7_aihub242_a1r31_lr1e5.yaml`이고, 434 최종 팔 설정에 `init_extend_classes`만 더했다.
판정 기준은 결과 전에 `configs/w09b_s7_criteria.json`에 고정했다. 평가와 판정 도구는 다음과 같다.

- `python -m training.w09b.eval_new`: 신규 클래스 val의 이름별 Top1·Top5·n과 표본 부족 표시. 정답 상자가 없어 전체 사진을 넣는다.
- `python -m training.w09b.s7_judge --criteria configs/w09b_s7_criteria.json --criteria-sha <SHA> --baseline <시작 가중치 v2 val 평가>
  --candidate <후보 v2 val 평가> --new <후보 신규 평가>`: 기존 클래스 회귀(v2 val, 시작 가중치 대비 하락 상한)와 신규 클래스
  하한을 정수로 판정한다. 기준 SHA, 시작 가중치 평가 SHA, 평가 입력·모델 일치를 대조한다.

2026-11-10 결과: seed 42·43 모두 판정 통과다. seed 42의 v2 val은 gt_top1 12,007/13,971(기준선 11,997), det_top5 11,745/12,237(11,746)이다. 신규 Top1은 계란후라이 554/566, 그린샐러드 773/774, 사과 699/699다. 신규 val은 같은 242 원천에서 나왔으므로, 실제 사용자 사진 성능은 따로 확인해야 한다.

이 결과의 INT8 후보가 G2 회귀 게이트(`ml/evaluation/README.md`)를 통과해 `nyamnyam-vision` v2로 등록되었다(S15P31E101-637). 2026-11-12에 Production으로 승격되었다.

교정된 396종 재학습: `python ml/training/train_classifier.py --config ml/training/configs/convnext_t_384_v3.yaml --out C:/aihub/runs`.
이 설정은 기존 v2와 같은 12 epoch 설정이다. v3는 추론 아티팩트의 `exif_transpose`가 true다.

### 승인 쌍 이어 학습 (S15P31E101-760)

`ml/datasets/correction_compose.py`가 만든 합친 입력으로 운영 모델에서 이어 학습한다. 합친 입력은 분할 v2 변환 결과와 같은
조건(train·val 행만, `split_version`·`freeze_record_sha256`)을 지키고, 클래스는 기준 모델과 같다. 그래서 `init_extend_classes`
없이 시작 가중치를 그대로 싣는다. 사진 루트는 합친 입력의 `root/`다. 합치기 규칙은 `ml/datasets/README.md`
"승인 쌍 재학습 입력과 평가셋" 절에 있다. 합치기는 학습할 서버에서 돌린다. `root/`의 링크 대상이 절대 경로라서 다른 PC에서 합친
폴더를 옮기면 링크가 깨지기 때문이다.

```bash
python ml/training/train_classifier.py --config <init_extend_classes가 없는 팔 설정> --out <실행 폴더> \
    --set dataset_dir=<합친 입력> image_root=<합친 입력>/root "dataset_labels_sha256='<합친 labels.csv SHA>'" \
    init_checkpoint=<운영 모델 best.pt> "init_checkpoint_sha256='<SHA>'" init_classes_json=<운영 모델 run classes.json>
```

`correction_compose.py`는 끝날 때 위 `--set` 값 가운데 데이터셋 세 개를 로그로 출력한다. GPU 서버에서 실제로 재학습하는 일과
팔 설정을 고르는 일은 이 업무 범위 밖이다.

MLflow run 태그는 다음과 같다. 모든 run에 `dataset_version`과 `dataset_labels_sha256`(학습 `labels.csv`의 SHA-256)이 남는다.
`stats.json`에 `correction` 절이 있으면
`correction_dataset_version`·`correction_input_sha256`도 남는다. 새 모델과 운영 모델의 승인 쌍 평가셋 비교는
`ml/evaluation/README.md` "승인 쌍 평가셋 비교" 절에 있다.

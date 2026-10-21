# training — 학습

사전학습 모델 fine-tune 스크립트를 둔다(plan.md 8장: 소규모 데이터셋으로 1회전). 베이스 모델은 timm의 ImageNet 사전학습
분류기(ConvNeXt-Tiny 또는 EfficientNet-B0)이고, 첫 실험으로 모델·해상도를 정한다(S15P31E101-84·86).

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
| `configs/base.yaml` | 기본값 전체를 보여 주는 참고 파일. 실행에는 쓰지 않으며, 실제 기본값의 출처는 `train_classifier.py`의 `DEFAULTS`다. 다른 파일은 바꾼 값만 적는다 |
| `configs/exp50_*.yaml` | 첫 실험: 50 클래스 부분집합, 모델 2종 × 해상도 224·384, 5 epoch |
| `configs/convnext_t_384.yaml`, `convnext_t_384_repeat.yaml` | 400 클래스 본 학습과 재현성 확인용 재학습 |
| `configs/convnext_t_384_v2.yaml` | v2 데이터셋(같은 음식 4쌍 병합, 396 클래스)으로 본 학습과 같은 설정 재학습 |

| 산출물(`<out>/<name>/`) | 내용 |
| --- | --- |
| `best.pt` | val top-1 최고 시점의 가중치 |
| `model.onnx` | opset 17, 배치 가변, fp32. 추론 서버는 onnxruntime으로 이것만 읽는다 |
| `classes.json` | 출력 인덱스 → 코드·이름·1인분 중량·영양 |
| `preprocess.json` | 서빙이 따를 값(입력 크기, 리사이즈 1.14배·중앙 크롭, bicubic, 정규화 상수, EXIF 정책)과 학습 조건의 기록(`training_crop`) |
| `result.json`, `history.json`, `config.yaml`, `train.log` | val/test top-1·top-5, 혼동 상위 20쌍, ONNX 최대 오차, epoch 기록 |

- 크롭(음식 상자 + 여백 10%, 상자가 없으면 dish, 그것도 없으면 전체)·증강·정규화는 학습 시점에 한다. v3 작업본은 빌드 단계에서 EXIF 방향을 반영한다. `exif_transpose`는 서빙 원본의 회전 정책이며 데이터셋 메타데이터와 다르면 중단한다.
- **test top-1은 라벨 상자로 크롭한 사진 기준**이다. 서빙 입력(사용자 폰 사진)에는 상자가 없어 전체 사진을 넣으므로 실제 정확도는 이보다 낮을 수 있다. 전체 사진 기준 평가는 S15P31E101-87에서 한다. `preprocess.json`의 `training_crop`은 서빙이 적용하는 값이 아니라 학습 조건의 기록이다.
- 설정 파일과 `--set`의 키는 `DEFAULTS`에 있는 것만 받는다. 오타(`epoch: 5`)는 오류로 멈춘다.
- bf16 자동 혼합 정밀도, channels_last, AdamW + 워밍업 + 코사인, 라벨 스무딩 0.1, 첫 epoch는 분류 헤드만 학습.
- 8GB GPU에서 ConvNeXt-T 384px 배치 32가 돈다. 메모리가 모자라면 `--set batch_size=16`.
- CPU 전용 환경은 `ml/requirements.txt`의 `--extra-index-url` 줄 없이 설치하면 CPU 빌드 torch가 설치된다.

검증: `python -m pytest ml/training/tests -q` (GPU·사전학습 가중치 없이 합성 데이터와 작은 모델로 돈다).

할 일: 이전 `split.json` 이어받기(데이터셋 v2), 평가·게이트 연결(S15P31E101-87), 등록(S15P31E101-88).

교정된 396종 재학습: `python ml/training/train_classifier.py --config ml/training/configs/convnext_t_384_v3.yaml --out C:/aihub/runs`.
기존 v2와 같은 12 epoch 설정이며, v3는 추론 아티팩트의 `exif_transpose`가 true다.

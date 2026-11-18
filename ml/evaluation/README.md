# evaluation — 오프라인 평가와 품질 게이트

## 지표

- **top-1 정확도**(게이트 기준), top-5
- 혼동 상위 쌍과 정확도가 낮은 클래스(관리자 웹·발표용)
- 실사용 사진의 음식명 P/R/F1(아래 `photo_meal` 채점기), 클래스 안/밖 분리, 확신도 임계값 곡선

평가는 `datasets/`의 고정된 평가 분할로 한다. 결과는 `--out` 폴더의 JSON에 남기고, `MLFLOW_TRACKING_URI`가 있으면 run 지표로도 남긴다.

## 분류기 평가 (`eval_classifier.py`, S15P31E101-87)

모델 폴더(`model.onnx` + `classes.json` + `preprocess.json`, `ml/training` 산출물)를 `classifier_runtime.py`로 연다.
전처리는 `preprocess.json`만 따르므로 학습 코드 없이 돈다. -88 서빙도 같은 런타임을 쓴다.

```bash
# 1) 고정 분할(test) 평가. 라벨 상자 크롭(학습 조건)과 전체 사진(탐지 상자가 하나 이하일 때의 서빙 조건)을 둘 다 잰다
python ml/evaluation/eval_classifier.py split --model <run 폴더> --dataset C:/aihub/datasets/aihub74-val-v1 --out C:/aihub/evals/split
python ml/evaluation/eval_classifier.py split --model <run 폴더> --dataset ... --out ... --no-box

# 2) 실사용 사진(photo_meal 라벨)을 전체 사진으로 추론해 preds.jsonl을 만들고 채점한다
python ml/evaluation/eval_classifier.py photos --model <run 폴더> --labels ml/evaluation/photo_meal/data/phone/labels.jsonl --out C:/aihub/evals/phone
cd ml/evaluation && python -m photo_meal.score --dataset photo_meal/data/phone/labels.jsonl --predictions C:/aihub/evals/phone/preds.jsonl
```

`photos`는 정답 음식명을 모델 클래스 이름과 대조해 **클래스 안(정확 일치 / 부분 일치) · 밖**으로 나눈다.
그리고 나눈 그룹마다 음식명 F1을 따로 낸다.
확신도 임계값 0.0-0.9의 P/R/F1 곡선과 "클래스 밖인데 확신도 0.5 이상"인 사진 목록은 `photos_result.json`에 남긴다.
분류기는 그램을 내지 않으므로 그램·kcal 지표는 보지 않는다(`--with-serving-kcal`을 주면 1인분 kcal을 넣어 참고용 합계만 본다).

### 승인 쌍 평가셋 비교 (`correction_compare.py`, S15P31E101-760)

새 모델과 현재 운영 모델을 승인 쌍 평가셋(`ml/datasets/correction_compose.py` 출력의 `correction-eval/`)의 test 분할에서
`eval_split`으로 평가한다(REQ-ADMIN-11, Q-ADMIN-09). 결과 JSON 하나에 두 모델의 top-1·top-5·평가 건수와 평가셋의
`dataset_version`·`input_sha256`·`labels.csv` SHA가 남는다.

```bash
python ml/evaluation/correction_compare.py --new <새 모델 폴더> --current <운영 모델 폴더> \
    --eval-set <합친 입력>/correction-eval --out C:/aihub/evals/correction-v1.json [--no-box]
```

- 모델이 모르는 클래스의 행은 `eval_split`이 뺀다. 그래서 모델마다 평가 건수 `n`을 평가셋 `labels.csv`의 test 행 수
  (`eval_set.rows`)와 대조한다. 결과에는 모델별 `dropped_rows`(빠진 행 수)와 `full_coverage`(모든 행 평가)가 남는다.
  두 모델 모두 모든 행을 평가했으면 `all_rows_evaluated`가 true다. 빠진 행이 있으면 모델마다 경고를 남긴다.
  두 모델이 같은 수의 행을 잃으면 `same_n`은 true이므로, 같은 평가 데이터인지는 `all_rows_evaluated`로 본다.
- 두 모델의 건수가 다르면 `same_n`이 false이고 경고를 남긴다.
- 교체 판정은 하지 않는다. 교체 게이트(`gate.py`) 조건은 바꾸지 않았다. 가장 헷갈린 음식 쌍 수(Q-ADMIN-10)는 미결이라 남기지 않는다.
- `MLFLOW_TRACKING_URI`가 있으면 experiment `vision-classifier-eval`에 run 하나로 기록한다. 태그는 승인 쌍 버전·입력 SHA와
  두 모델 폴더이고, 지표는 `new_top1`·`current_top1`처럼 역할을 앞에 붙인다. 결과 JSON도 올린다.

## CPU 추론 지연 (`latency.py`, S15P31E101-235)

서빙은 앱 서버(2 vCPU, GPU 없음)의 onnxruntime CPU다. 기준은 사진 한 장 모델 추론 p95 1초 이하다(2026-10-23 확정).

```bash
# 학습 환경: 동적 int8 모델 폴더를 만든다. 짝 파일도 복사하므로 eval_classifier.py로 int8 정확도를 그대로 잴 수 있다
python ml/evaluation/latency.py quantize --model <run 폴더> --out <run 폴더>/int8

# 측정 환경: numpy와 onnxruntime만 쓴다. 배포된 서빙 이미지에는 onnxruntime이 없으므로
# 앱 서버에서는 임시 컨테이너에 설치해 잰다. 끝나면 이미지와 /tmp/latency를 지운다
docker run --rm --cpus 2 -v /tmp/latency:/w python:3.12-slim sh -c \
    "pip install -q onnxruntime numpy && python /w/latency.py measure --model /w/fp32 --model /w/int8 --threads 2 --out /w/latency.json"
```

- 입력은 `preprocess.json` 크기의 난수 텐서이고 전처리 시간은 넣지 않는다. 결과는 p50·p95·평균과 `within_budget`이다.
- 동적 양자화는 MatMul 가중치만 int8로 바꾼다. ConvNeXt의 pointwise 층이 여기에 해당한다.
  onnxruntime 기본 연산자 목록을 그대로 쓰면 depthwise Conv까지 ConvInteger로 바뀌어 이 CPU에서 fp32보다 2-3배 느려진다.

앱 서버 측정 결과(2026-10-25·26, Xeon Platinum 8259CL, `--cpus 2`, 스레드 2, 50회, 384px):

| 모델 | 크기 | p50 | p95 | 1초 예산 |
| --- | --- | --- | --- | --- |
| 통합 ConvNeXt-T fp32 | 109MB | 0.31초 | 0.37초 | 통과 |
| 통합 ConvNeXt-T 동적 int8 | 33MB | 0.25초 | 0.31초 | 통과 |
| ConvNeXt-B CLIP fp32 | 335MB | 1.07초 | 1.39초 | 초과 |
| ConvNeXt-B CLIP 동적 int8 | 96MB | 0.74초 | 0.96초 | 통과 |

int8 정확도 손실은 통합 test 전체 사진 기준 0.2%p 안팎이다(`ml/training/README.md` 통합 데이터셋 학습 결과 절).

## 기존 396종 Top1 하락 진단 (`top1_diagnosis/`, S15P31E101-433)

G1(S15P31E101-411)에서 B8의 기존79 S1이 v3보다 낮았던 원인을 나눈다. 판정 수치와 함수는 커밋된 `ml/guard/g2-rules.json`과
`guard.judge`에서 읽는다. 규칙 파일이 커밋본과 다르면 코드 3, 봉인 경로나 이미 있는 출력은 코드 2로 거부한다.
결과 JSON과 원장 행은 함께 쓴다. 명령은 `ml/`에서 실행한다.

```bash
# P1 사전 제한: 411 저장 벡터에서 B8 점수를 396코드로 제한해 다시 센다. 모델 실행 0회
python -m evaluation.top1_diagnosis.p1 --s411 <411 out-v1> --stage-summary-sha <SHA256> \
    --out <결과.json> --ledger <원장.jsonl> --run-id <ID>

# P2 크롭 규칙: B8에 v3 크롭 규칙을 적용한 팔과 자기 규칙 팔을 CPU onnxruntime으로 비교한다
python -m evaluation.top1_diagnosis.p2 --s411 <411 out-v1> --stage-summary-sha <SHA256> \
    --model <B8 int8 폴더> --rule-model <v3 폴더> --out <결과.json> --ledger <원장.jsonl> --run-id <ID>
```

- 411 입력은 `s3/receipt.json`과 `stage-summary.json`의 SHA 사슬로 대조하고, 다르면 코드 4다.
  `stage-summary.json`의 SHA는 411 안의 영수증에 없으므로 `--stage-summary-sha`로 기대값을 넘긴다.
- P1은 마스크 전 B8·v3 Top1이 411 D1과 음식마다 같아야 진행한다. 군집 하나를 뺀 하위 자료로 불안정을 표시한다.
- P2의 크롭 규칙은 `preprocess.json`의 크기·보간·EXIF·`training_crop` 항목이고, 정규화는 모델 값을 쓴다.
  두 규칙이 같으면 한 번만 추론한다. 자기 규칙 팔은 411 벡터와 대조해 재현 여부를 낸다.
- P3는 분할 v2(S15P31E101-432) 깨끗한 공통 test의 진단 절반에서 v3·B8 FP·B8 INT8의 기존396 Top1을 잰다.
  P1 출력(`--p1`, `--p1-sha`)과 함께 `guard.judge.diagnose`로 최종 판정을 낸다. 다시 계산한 P1 회복이 P1 출력과 다르면 코드 2다.
- P3는 서버에서 `guard.gpu_launch start --budget-stage S2 --timeout-seconds 1800`으로 기동한다. 1800초는 규칙
  `stops.S2.p3_max_minutes`(30분)이고, `gpu_launch`는 단계 실행 상한(60분)만 보므로 직접 준다. 기동 뒤 원장의
  `gpu_start` 행에서 `budget_stage`가 S2이고 `timeout_seconds`가 1800 이하인지 확인한다. 추론은 CPU onnxruntime이다.
- P4는 v2 val에서 B8 INT8 로그 확률을 학습 사전확률로 보정하고(`τ·log 사전확률`을 뺀다), τ를 −2.00~2.00에서
  val로만 고른다. CPU로 돈다.
- 핀 JSON에는 모델마다 `classes.json`, `model.onnx`, `preprocess.json` 세 파일의 SHA가 모두 있어야 하고, 원장 행에는
  그 파일별 SHA를 그대로 남긴다. `code_dirty`는 `ml/evaluation`과 `ml/guard`의 미커밋 변경을 본다.
- 두 도구 모두 동결 기록 SHA(`--freeze-sha`), manifest SHA, `labels.csv` SHA를 대조하고 모델 파일을 `--pins`와 대조한다.
  고르지 않은 평가 묶음의 사진(P3은 게이트 절반·val, P4는 test 전체)은 열지 않는다. 열려 하면 코드 2로 멈춘다.

```bash
python -m evaluation.top1_diagnosis.p3 --freeze <동결 기록> --freeze-sha <SHA256> --manifest <manifest> \
    --dataset <aihub-union-build-v1> --v3 <v3 폴더> --b8 <B8 int8 폴더> --b8-fp <B8 FP 폴더> --pins <핀 JSON> \
    --p1 <P1 출력> --p1-sha <SHA256> --out <결과.json> --ledger <원장.jsonl> --run-id <ID>
python -m evaluation.top1_diagnosis.p4 --freeze <동결 기록> --freeze-sha <SHA256> --manifest <manifest> \
    --dataset <aihub-union-build-v1> --v3 <v3 폴더> --b8 <B8 int8 폴더> --pins <핀 JSON> \
    --out <결과.json> --ledger <원장.jsonl> --run-id <ID>
```

### 게이트 절반 회귀 게이트 (`gate_half.py`, S15P31E101-627)

427 플랜 2.7의 기존396 회귀 게이트다. 깨끗한 공통 test의 게이트 절반에서 S8을 통과한 후보 INT8, v3 FP32,
Production FP32(실행 당시 Production인 v1, 통합 T fp32)의 기존396 Top1을 같은 행으로 잰다. 판정은 `guard.judge.regression`이다.
통과는 후보가 v3 이상이고 Production 이상인 것이다. 5%p 넘게 떨어진 클래스 목록은 기준별로 n과 함께 내며 보고용이다.

- 게이트 절반은 최종 후보 하나에 한 번만 쓴다(427 T28). 접근 원장은 D6과 같은 규칙 `d6.access_ledger` 하나이고,
  다른 경로면 코드 6이다. 사진을 열기 전에 원장 잠금 안에서 `G2-gate-access` 행과 표지 파일(`<원장>.gate-anchor.json`)을
  찾고, 있으면 코드 6으로 멈춘다. 없으면 둘을 먼저 쓰므로 계산이 실패해도 접근은 1회로 센다. 표지 뒤 원장이 잘리면 코드 10이다.
- 후보 핀은 S8 `requant check` 출력(`--s8`, `--s8-sha`)의 `int8/` 파일 SHA, 후보 폴더 `requant.json`의 기록과 같아야 한다.
  다르면 코드 4다. 원장에 그 S8 출력의 `S8-check` 행(종료 코드 0)이 없으면 코드 2다.
- onnxruntime 스레드는 `--ort-threads`로 막는다. 전처리 `--workers`와 합이 48을 넘으면 코드 2다.
- 진단 절반·나머지 test·val 사진은 막힌 경로이고 열지 않는다. 서버에서는 `gpu_launch --budget-stage S8`로 띄운다.
- 2026-11-11 실행(434·436 합친 1,020클래스 후보 INT8, 한 번): 게이트 절반 2,663장의 기존396 Top1은 후보 2,440, Production 2,417, v3 2,303으로 통과했다.
  클래스당 n이 4~12장이라 하락 클래스 목록은 한 장 차이에도 생긴다.

```bash
python -m evaluation.top1_diagnosis.gate_half --freeze <동결 기록> --freeze-sha <SHA256> --manifest <manifest> \
    --dataset <aihub-union-build-v1> --candidate <후보 int8 폴더> --s8 <S8 check 출력> --s8-sha <SHA256> \
    --v3 <v3 폴더> --production <Production 폴더> --pins <핀 JSON> --out <결과.json> --ledger <원장.jsonl> --run-id <ID>
```

## 텍스트 사전과 순위 결합 (`text_fusion/`, S15P31E101-437)

W10 경로다. 텍스트 사전 v2(`text-dictionary-v2.json`)는 사전 v1의 1,017코드 뒤에 W03 1군·2군 이름 58개를
`local-name:v1:<이름>` ID로 붙인다. 양념밥은 정답 이름 두 개(후리가케양념밥·김가루양념밥)로 따로 넣는다. 결합 규칙은 커밋된 `g2-rules.json`의 `w10`에서만 읽고 인자로 받지 않는다.
분류기 1~4위는 그대로 두고, 5위에 텍스트 순위에서 1~4위에 없는 가장 높은 후보를 넣는다. 원점수는 섞지 않는다.

```bash
# 사전 검사. 앞 1,017행이 v1과 다르거나 포괄명·평가 제외 이름이 있으면 코드 2
python -m evaluation.text_fusion.dictionary check

# 결합. 입력은 미리 계산한 분류기 1,017 점수와 텍스트 사전 전체 점수다. 사전 SHA가 w10과 다르면 코드 4
python -m evaluation.text_fusion.fusion run --classifier <분류기 점수.json> --text <텍스트 점수.json> \
    --out <결과.json> --ledger <원장.jsonl> --run-id <ID>
```

- 분류기 점수 파일은 `model_sha256`, 텍스트 점수 파일은 `model_id`와 `runtime_sha256`을 반드시 담는다. 없으면 코드 2다.
  받은 값은 결과의 `inputs`와 원장 행에 그대로 옮긴다.
- 결합 결과를 W02 채점기(`food_scoring/`)로 채점할 때는 정의의 `dictionary`에 사전 v2의 모든 ID(1,075개)를 넣는다.
  W02는 사전에 없는 후보가 하나라도 있으면 그 영역의 후보 전체를 오류로 센다. 그래서 확장 ID가 5위에 들어간 영역이
  분류기 1위가 맞아도 실패가 된다(리뷰 F1). W02 코드는 바꾸지 않는다.
- `fusion run`은 텍스트 특징을 계산하지 않는다. 미리 계산한 점수 파일만 받는다.
- 채택은 v2 val 정답 크롭에서 결합 Top5가 분류기 단독보다 0.5%p 넘게 떨어지지 않을 때다. 개발 21사진은 보고만 한다.

### G2-S6 결합 비교 실행 (`s6_val.py`, S15P31E101-560)

v2 val 정답 크롭에서 분류기 INT8 점수와 SigLIP2 텍스트 점수를 함께 내고, 위 결합 규칙으로 채택을 판정한다.
val 행과 정답 크롭은 `training.w09a.eval_v2val`과 같다. 두 모델은 분류기 `preprocess.json` 크롭 규칙으로 자른 같은 영역을 받는다.
텍스트 모델은 411과 같은 `google/siglip2-base-patch16-224`(revision `75de2d55`)이고, 파일 SHA는 코드에 고정했다.
텍스트 입력 정책도 411과 같다(소문자, 64토큰, BOS 없음·EOS 있음, 오른쪽 패딩).
실행 환경은 `ml/detection`의 OWLv2 overlay다. `transformers`·`tokenizers`·`torch` 버전이 `ml/detection/env-lock.json`과
다르면 코드 2다. `transformers`는 텍스트 점수기를 만들 때만 불러오므로 `ml/requirements.txt`에는 없다.

서버에서는 `guard.gpu_launch start` 아래에서 돌린다. 434 서버 실행 방식을 따른다.

```bash
export PYTHONPATH=<overlay>:$PWD HF_HUB_OFFLINE=1 TRANSFORMERS_OFFLINE=1 CUDA_VISIBLE_DEVICES=0 \
    OMP_NUM_THREADS=4 MKL_NUM_THREADS=4 OPENBLAS_NUM_THREADS=4 NUMEXPR_NUM_THREADS=4
python -m guard.gpu_launch start --run-id <ID> --budget-stage S6 --timeout-seconds 3300 \
    --manifest <434 묶음 manifest.json> --frozen-record <434 동결 기록> --config <설정> --ledger <원장.jsonl> --log <로그> -- \
  python -m evaluation.text_fusion.s6_val --dataset <변환기 출력> --labels-sha <SHA> --image-root <union 폴더> \
    --crop-source <crop_source.jsonl> --crop-source-sha <SHA> --model-dir <후보 INT8 폴더> \
    --pin model.onnx=<SHA> --pin classes.json=<SHA> --pin preprocess.json=<SHA> \
    --reference <434 후보 INT8 평가.json> --reference-sha <SHA> --text-model-dir <SigLIP2 폴더> \
    --out <결과.json> --rows-out <행별.jsonl> --ledger <원장.jsonl> --run-id <ID>
```

- `--reference`는 같은 후보를 434 `eval_v2val`로 잰 INT8 결과다. 정밀도가 INT8이 아니거나 모델·labels·크롭 원천 SHA가
  다르면 코드 4다. 분류기 정답 크롭 Top1·Top5는 그 결과의 `gt_top1`·`gt_top5`와 나란히 `reference_434`에 남는다.
- 정밀도는 그래프로 확인하고 규칙 `w10.adoption.precision`(INT8)과 같아야 한다. 다르면 코드 2다.
- CPU 스레드는 전처리 `--workers`(8, SigLIP2 픽셀 변환 포함) + onnxruntime `--ort-threads`(8) + torch `--torch-threads`(4)
  + 수치 라이브러리 환경 변수의 최댓값(4)이다. 합계가 48을 넘거나, 네 환경 변수 중 하나라도 없으면 코드 2다.
  tokenizers 스레드 풀은 도구가 `TOKENIZERS_PARALLELISM=false`, `RAYON_NUM_THREADS=1`로 막는다.
- 시간: 434 S8 INT8 평가(정답·탐지 26,208크롭, 1,972초)로 보면 정답 크롭 13,971장의 분류기 계산은 약 18분이다.
  SigLIP2 계산과 픽셀 변환이 더해지므로 실측 전 추정은 20~30분이다. S6 GPU 상한은 실행당·단계 합계 60분이라
  재실행 여유가 거의 없다. 그래서 `--timeout-seconds`는 3,300초로 둔다.
- 결과에는 분류기·텍스트·결합 Top1·Top5, 5위 교체 수, 확장 ID 교체 수, 얻은 것·잃은 것과 채택 판정이 남는다.
  텍스트 런타임 버전·장치 이름과 lock SHA(`text_runtime_sha256`)도 남는다. 행별 출력에는 영역마다 세 Top5가 남는다.

## 품질 게이트 (`gate.py`, ADR-11, REQ-ADMIN-11·12)

```
새 모델 test top-1 ≥ 현재 Production 모델 test top-1  →  통과(종료 코드 0)
평가 데이터(dataset_version)가 다르다                  →  실패(비교 불가)
현재 Production이 없다(첫 등록)                        →  통과
```

```bash
python ml/evaluation/gate.py --new C:/aihub/runs/convnext_t_384/result.json [--production <result.json>] [--out gate.json]
```

- 현재 Production은 `--production` 파일, 또는 `MLFLOW_TRACKING_URI`가 있으면 레지스트리 `nyamnyam-vision`의 Production 버전 run에서 읽는다.
- 통과하면 `registry/`가 `Staging`으로 등록한다. `Production` 승격은 사람이 승인한다. 실패하면 등록하지 않고 지표만 남긴다.
- 종료 코드: 0 통과, 1 실패, 2 입력 오류.

## 실사용 사진 평가셋 (`photo_meal/data/phone/`, git 제외)

팀이 폰으로 찍은 끼니 사진 30-50장을 `photo_meal/data/phone/images/`에 두고 `labels.jsonl`을 아래 형식으로 적는다.
**음식명만 있어도 된다.** 포장에 kcal·그램이 보이면 함께 적고 `kcal_source: package`로 둔다. 상품 사진이나 인터넷 사진은 넣지 않는다.

```json
{"id": "p001", "image": "images/p001.jpg", "meal_type": "LUNCH", "items": [{"name": "제육덮밥"}]}
{"id": "p002", "image": "images/p002.jpg", "meal_type": "LUNCH", "items": [{"name": "참치마요삼각김밥", "grams": 100, "kcal": 190, "kcal_source": "package"}]}
```

v1 평가셋 31장(`yumyum/ai/eval/dataset`)은 상품 사진이 섞여 있어 저장소에 넣지 않고 "v1 Claude 기준선과의 비교"에만 로컬로 쓴다.

## 사진 식사 정확도 채점 (`photo_meal/`)

v1 `ai/eval/eval_photo_meal.py`의 채점부를 이식했다. 모델을 호출하지 않고
**정답 라벨 + 예측 JSONL**만으로 음식명·그램·kcal 정확도를 잰다. 그래서 Vision 베이스
모델이 무엇이 되든(Claude Vision, fine-tune 분류기 + 영양 조회 등) 같은 잣대로 비교할 수 있다.
예측을 만드는 실행기는 `eval_classifier.py photos`, 게이트는 `gate.py`다.

v1에서 다음 세 가지는 옮기지 않았다. 이 세 가지는 v1 라우터·식약처 서비스에 묶여 있었다.

- v1 ADR-1(식약처 DB 조회 vs Vision 직접 추정) 비교 arm
- v1 프롬프트 변주 실행
- Claude 비용 집계

### 실행

```bash
cd ml/evaluation
python -m photo_meal.score --dataset photo_meal/data/labels.jsonl \
    --predictions photo_meal/results/preds.jsonl --out photo_meal/results/score.json
python -m pytest tests          # 단위 테스트 (pytest 필요)
```

`photo_meal/data/`와 `photo_meal/results/`는 gitignore된다. 평가셋 사진·라벨은 git에 넣지 않는다.
v1 평가셋(사진 31장)은 v1 저장소 `ai/eval/dataset/`에 있다. 상품 사진이 섞여 있어 출처를 확인하기 전에는 공유 저장소에 올리지 않는다.

### 라벨 (`labels.jsonl`, 사진 1장당 한 줄)

| 필드 | 필수 | 설명 |
| --- | --- | --- |
| `id` | O | 사진 식별자 |
| `image` | O | 라벨 파일 기준 상대 경로 (jpg·png·webp) |
| `meal_type` | O | `BREAKFAST` / `LUNCH` / `DINNER` / `SNACK` |
| `kind` | - | `single` 단품 / `multi` 여러 접시 / `composite` 복합 한식. 기본 `single` |
| `items[].name` | O | 정답 음식명 |
| `items[].grams` | - | 실제 무게. 저울 실측 또는 포장 표기. 없으면 그램 지표에서 빠진다(이름만 있는 실사용 라벨 허용) |
| `items[].kcal` | - | 있으면 kcal·밀도 오차도 잰다 |
| `items[].kcal_source` | kcal 있으면 O | `package` / `scale+db` / `mfds`. DB에서 베낀 정답을 갈라 보려고 적는다 |
| `items[].aliases` | - | 모델이 다르게 부를 수 있는 이름 |
| `total_only` | - | 항목 정답 없이 합계만 아는 사진(칸 나뉜 도시락). 이때 `total_kcal` 필수 |
| `total_kcal`, `total_grams` | - | 사진 합계 정답 |

### 예측 (`preds.jsonl`, 사진 1장당 한 줄)

```json
{"id": "0001", "detected_items": [{"name": "제육덮밥", "estimated_grams": 480, "kcal": 760}], "error": null}
```

예측이 없거나 `error`가 있는 사진은 빈 예측으로 채점한다(미검출로 잡힌다).

### 지표

| 지표 | 뜻 |
| --- | --- |
| 음식명 P·R·F1 | 정답·예측을 정규화한 이름(괄호·공백 제거)으로 1:1 배정. 별칭 일치는 정확, 포함 관계는 부분 일치 |
| 그램 / 항목 kcal MAPE | 배정된 항목의 절대 백분율 오차 |
| 밀도(kcal/g) MAPE | 그램 오차를 소거한 계수 오차. kcal 오차는 그램·계수 오차가 상쇄될 수 있어 따로 본다 |
| 합계 kcal MAPE·편향 | 사용자에게 보이는 총 칼로리. 편향이 +50%를 넘는 사진은 이중 계산 의심 |

`total_only` 사진은 항목 지표(tp·fp·fn)에 넣지 않고 합계 지표에만 쓴다.

### v1 기준선 (2026-09, 사진 31장, `claude-opus-4-5-20251101`)

v1 원시 예측을 이 채점기로 다시 채점해 v1 결과와 같은 값이 나오는 것을 확인했다.

| 지표 | 값 |
| --- | --- |
| 음식명 P / R / F1 | 0.708 / 0.85 / 0.773 |
| 그램 MAPE | 19.04% |
| 항목 kcal MAPE | 20.84% |
| 밀도 MAPE | 22.36% |
| 합계 kcal MAPE | 26.35% |
| 합계 kcal 편향 | +12.47% (이중 계산 의심 2장) |

v1 프롬프트의 핵심은 "요리 전체와 구성 재료를 동시에 나열하지 말 것"이라는 규칙이다.
이 규칙 하나로 F1이 0.377에서 0.773으로, 과검출이 49건에서 7건으로 줄었다.

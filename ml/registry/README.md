# registry — MLflow 등록·승격

- 모델 이름: `nyamnyam-vision`(추론 서버 `VISION_MODEL_NAME` 기본값과 같다).
- 품질 게이트를 통과한 run의 모델을 등록하고 `Staging`으로 둔다.
- 사람이 관리자 웹 모델 화면(Spring이 MLflow REST를 프록시, S15P31E101-655)에서 확인한 뒤 `Production`으로 승격한다. 웹을 쓸 수 없으면 아래 스크립트로 한다.
- 추론 서버는 재기동 시 `Production` 버전을 받는다(`ai/app/model_loader.py`). 레지스트리 장애 시 마지막 로컬 캐시로 기동한다.

## 등록 스크립트 (`register.py`, S15P31E101-88)

```bash
# 서버 없이 학습한 로컬 산출물 폴더를 run으로 올리고 등록 (게이트 결과를 함께 주면 실패 시 거부)
MLFLOW_TRACKING_URI=http://localhost:5000 python ml/registry/register.py \
    --run-dir C:/aihub/runs/convnext_t_384 --gate-json C:/aihub/evals/gate.json

# 이미 MLflow에 있는 run(model/ 아티팩트 포함)을 등록
python ml/registry/register.py --run-id <run_id> --gate-json ...
```

- `--run-dir`는 `result.json`·`config.yaml`·`history.json`을 파라미터·지표·아티팩트로 올린다.
  또 `model.onnx`·`classes.json`·`preprocess.json`을 `model/` 아래에 올린다. 추론 서버는 `models:/nyamnyam-vision/<버전>`을 내려받아 이 세 파일을 찾는다.
- `--gate-json`의 `passed`가 false면 등록하지 않는다(REQ-ADMIN-12). 종료 코드는 0이 등록, 1이 거부, 2가 입력·서버 오류다.
- Production 승격은 하지 않는다. 사람이 승인한다(REQ-ADMIN-13).

검증: `python -m pytest ml/registry/tests -q` (sqlite 백엔드로 서버 없이 돈다).

### G2 회귀 게이트 결과로 등록 (S15P31E101-637)

- `--gate-json`은 `gate.py` 결과(`passed`) 외에 G2 회귀 게이트 출력(`evaluation.top1_diagnosis.gate_half`, `stage` `G2-gate`)도 받는다.
  통과 여부는 `regression.pass`이고, 사유 태그에 기존396 Top1 정답 수와 분모가 들어간다.
- G2-gate 결과에는 후보 핀(세 파일 SHA)이 있어야 한다. 핀이 `--run-dir`의 파일과 다르면 MLflow에 손대기 전에 종료 코드 2로 멈춘다.
  핀이 있는 게이트 결과는 파일을 대조할 수 있는 `--run-dir`로만 등록한다.
- `--tag KEY=VALUE`는 모델 버전 태그다(여러 번). `registered_by`·`gate_passed`·`gate_reason`은 덮어쓰지 못한다.
- `--evidence PATH`는 판정 근거 파일을 run의 `evidence/`에 올린다(여러 번). 추론 서버가 받는 `model/`에는 들어가지 않는다.

```bash
python ml/registry/register.py --run-dir <INT8 폴더> --gate-json gate.json \
    --tag candidate_model_sha256=<sha> --tag rules=g2-rules-v5:<sha> \
    --evidence manifest.json --evidence gate.json
```

### 탐지 모델 등록 (`--kind detector`, S15P31E101-661)

음식 상자 탐지 모델은 이름 `nyamnyam-vision-detector`로 따로 등록한다. 분류 모델과 버전·승격·되돌리기가 서로 영향을 주지 않는다.

```bash
python ml/registry/register.py --kind detector --run-dir <model.onnx·detector.json 폴더> \
    --score-v1 ml/evaluation/detection_serving/results/score-v1-fp32.json \
    --g1 ml/evaluation/detection_serving/results/g1.json \
    --exceptions ml/evaluation/detection_serving/exceptions.json
```

- 게이트 입력 셋이 모두 있어야 한다. 하나라도 없거나 미달이면 종료 코드 1이고 MLflow에 손대지 않는다.
  - 1차 기준 C2·C3: `score-v1`에서 fp32·임계 0.10·P0·`detector.json`의 상한 행이 재현율 0.85 이상, 과검출 평균 1.0 이하, 3개 이상 10% 이하다.
  - G1: 크롭 분류 게이트가 통과했고, 잰 모델 SHA와 `detector.json`이 올릴 파일과 같다. `crop_margin`은 G1이 고른 값이어야 한다.
  - 예외 기록: 필요한 예외는 측정값이 정한다. `C4`는 늘 필요하다. G1 결과의 IoU 재현율이 0.85 미만이면 `C2-serving`, 상자 2개 이상 비율이 10%를 넘으면 `M2`가 필요하다. 필요한 항목마다 승인자(`approved_by`)가 적혀 있어야 한다. 기록에서 항목을 지워도 통과하지 못한다.
  - 탐지 모델 이름은 `--kind detector`로만 등록한다. `--run-id`나 분류 경로로는 등록할 수 없고, 탐지 모델을 분류 모델 이름으로도 올릴 수 없다.
- 세 파일은 run의 `evidence/`에 올라간다. 버전은 Staging으로 등록된다.
- 승격은 관리자 웹 화면이 아니라 아래 스크립트로 한다(관리자 화면은 분류 모델만 다룬다. `docs/requirements/admin-ml.md` Q-ADMIN-12).
  승격할 때 `approved_by`·`approved_at`·`approved_via=script` 태그를 남긴다.
- 탐지 끄기: 탐지 모델 버전을 Archived로 내리고 ai를 재기동한다. ai는 레지스트리에 Production 버전이 없으면 탐지 캐시를 지우고 사진 전체를 분류한다.
  레지스트리 장애 중이면 ai의 `VISION_DETECTOR_ENABLED=false`나 backend의 `AI_VISION_DETECT_ENABLED=false`로 끈다.
- Staging 확인용 ai는 `VISION_DETECTOR_STAGE=Staging`으로 띄운다. 탐지 캐시는 stage가 같을 때만 쓰이므로 운영 캐시와 섞여도 다른 stage의 모델이 뜨지 않는다.

```python
from mlflow import MlflowClient
c = MlflowClient()
c.transition_model_version_stage("nyamnyam-vision-detector", "<버전>", "Production", archive_existing_versions=True)
for k, v in {"approved_by": "<승인자>", "approved_at": "<시각>", "approved_via": "script"}.items():
    c.set_model_version_tag("nyamnyam-vision-detector", "<버전>", k, v)
```

## 교체와 되돌리기

추론 서버는 기동할 때 `VISION_MODEL_STAGE`(기본 `Production`) stage의 **가장 높은 버전**을 받는다. 그래서 stage 전환 뒤에는 ai 컨테이너를 재기동해야 반영된다.

1. **교체 전 확인(Staging):** 별도 ai 인스턴스를 `VISION_MODEL_STAGE=Staging`으로 띄운다. `/ai/health`의 `vision_model.version`이 새 버전이고 `ready`가 true인지,
   샘플 사진이 200으로 응답하는지 본다. 운영 ai는 그대로 둔다.
   이 인스턴스는 **운영과 다른 모델 캐시**(별도 볼륨이나 `MODEL_CACHE_DIR`)를 쓴다. 캐시는 모델 이름으로만 나뉘고 stage를 구분하지 않는다.
   그래서 운영 볼륨 `ai-model-cache`를 함께 쓰면, 레지스트리 장애 중 운영 ai가 재기동할 때 승인 전 Staging 모델로 뜬다.
2. **승격(사람):** 새 버전을 Production으로 올리면서 기존 Production을 보관한다(`archive_existing_versions=True`). 승인자를 버전 태그 `approved_by`에 남긴다.
   관리자 웹 모델 화면(`/admin/models`, S15P31E101-655)에서 하면 Spring이 이 옵션으로 올리고 `approved_by=member:<회원 ID>`, `approved_at`, `approved_via=admin-web`, `previous_production` 태그를 쓴다.
   화면이 본 Production 버전이 그 사이 바뀌었으면 아무것도 바꾸지 않는다. 아래 스크립트는 웹을 쓸 수 없을 때의 대체 방법이다.
3. **반영:** 운영 ai 컨테이너를 재기동하고 `/ai/health`의 버전이 새 버전인지 본다.
4. **되돌리기:** 이전 버전을 `archive_existing_versions=True`로 Production에 올린다(새 버전은 Archived가 된다). 관리자 웹에서는 Archived 행의 "되돌리기"다. 그 뒤 ai를 재기동하고 health 버전을 본다.
   보관 옵션 없이 이전 버전만 올리면 두 버전이 함께 Production이 되고, 로더는 더 높은 새 버전을 받는다(S15P31E101-637 로컬 재현).

```python
from mlflow import MlflowClient
c = MlflowClient()  # MLFLOW_TRACKING_URI는 데이터 서버 터널
c.transition_model_version_stage("nyamnyam-vision", "<이전 버전>", "Production", archive_existing_versions=True)
```

- 레지스트리에 닿지 못하면 ai는 마지막 로컬 캐시(마지막으로 받은 버전)로 기동한다. 되돌리기는 레지스트리가 살아 있을 때 재기동해야 반영된다.
- 응답의 `model.version`이 모든 인식 결과에 남으므로(REQ-ADMIN-16), 교체 전후 결과는 버전으로 나눠 볼 수 있다.

참고: MLflow 3은 stage 대신 alias(`@production` 등)를 권장한다. stage API는 폐기 예정 경고를 낸다.
ADR-11 문구대로 stage로 시작한다. alias로 전환할지는 결정이 필요한 항목이다.
MLflow 3에서는 파일 저장소(`./mlruns`)가 막혀 있다. 그래서 sqlite 이상을 쓴다.

별도 트랙의 남은 작업은 alias 전환 결정이다(S15P31E101-339). 전환하면 관리자 웹의 stage 의존도 함께 바꾼다. 완료 시점은 별도로 정한다.

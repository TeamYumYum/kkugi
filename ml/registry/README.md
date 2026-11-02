# registry — MLflow 등록·승격

- 모델 이름: `nyamnyam-vision`(추론 서버 `VISION_MODEL_NAME` 기본값과 같다).
- 품질 게이트를 통과한 run의 모델을 등록하고 `Staging`으로 둔다.
- 사람이 관리자 웹(Spring이 MLflow REST를 프록시) 또는 MLflow UI에서 확인한 뒤 `Production`으로 승격한다.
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

참고: MLflow 3은 stage 대신 alias(`@production` 등)를 권장한다. stage API는 폐기 예정 경고를 낸다.
ADR-11 문구대로 stage로 시작한다. alias로 전환할지는 결정이 필요한 항목이다.
MLflow 3에서는 파일 저장소(`./mlruns`)가 막혀 있다. 그래서 sqlite 이상을 쓴다.

별도 트랙의 남은 작업은 승격 스크립트와 alias 전환 결정이다. 완료 시점은 별도로 정한다.

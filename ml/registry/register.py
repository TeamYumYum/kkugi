"""분류기를 MLflow 레지스트리 `nyamnyam-vision`에 등록하고 Staging으로 둔다(S15P31E101-88, ADR-11, REQ-ADMIN-12·13).

    # 서버 없이 학습한 로컬 산출물 폴더를 run으로 올리고 등록
    python ml/registry/register.py --run-dir C:/aihub/runs/convnext_t_384 --gate-json C:/aihub/evals/gate.json

    # 이미 MLflow에 있는 run의 model/ 아티팩트를 등록
    python ml/registry/register.py --run-id <run_id> --gate-json ...

    # G2 회귀 게이트 결과(stage G2-gate)로 등록하고 근거 태그·파일을 남긴다(S15P31E101-637)
    python ml/registry/register.py --run-dir <INT8 폴더> --gate-json gate.json \
        --tag candidate_model_sha256=<sha> --evidence manifest.json --evidence gate.json

`MLFLOW_TRACKING_URI`가 필요하다. `--gate-json`의 `passed`가 false면 등록하지 않는다(게이트 통과 모델만 교체 후보).
Production 승격은 하지 않는다. 사람이 MLflow UI나 관리자 웹에서 승인한다(REQ-ADMIN-13).
종료 코드: 0 등록됨, 1 게이트 실패로 거부, 2 입력·서버 오류.
"""

from __future__ import annotations

import argparse
import hashlib
import json
import re
import os
import sys
from pathlib import Path

MODEL_NAME = "nyamnyam-vision"
STAGE = "Staging"
MODEL_FILES = ("model.onnx", "classes.json", "preprocess.json")
# 음식 상자 탐지 모델(S15P31E101-661). 분류 모델과 이름·버전·승격을 따로 한다.
DETECTOR_NAME = "nyamnyam-vision-detector"
DETECTOR_FILES = ("model.onnx", "detector.json")
# 1차 기준(criteria.json)의 C2·C3을 보는 행. 탐지 모델의 1차 격자 구성이다.
DETECTOR_C2C3_ROW = {"model": "vit32-fp32", "thr": 0.1, "post": "P0"}
DETECTOR_C2_RECALL, DETECTOR_C3_OVER_MEAN, DETECTOR_C3_OVER3 = 0.85, 1.0, 0.10
# 2차 기준 M2(음식 하나짜리 사진에서 상자 2개 이상인 비율)의 문턱
DETECTOR_M2_MULTI_BOX = 0.10
RUN_FILES = ("config.yaml", "result.json", "history.json")
# register()가 직접 쓰는 버전 태그. --tag로 덮어쓰지 못한다.
RESERVED_TAGS = ("registered_by", "gate_passed", "gate_reason")
# MLflow가 받는 태그 키(영숫자·_·-·.·공백·/, 250자 이하)와 모델 버전 태그 값 길이(5000자 이하).
# 미리 막지 않으면 버전을 만든 뒤 태그 단계에서 실패해 근거 태그가 빠진 버전이 남는다(637 리뷰 F1).
TAG_KEY = re.compile(r"[\w.\- /]{1,250}")
TAG_VALUE_MAX = 5000


class RegisterError(RuntimeError):
    pass


def _g2_gate(d: dict) -> dict:
    """G2 회귀 게이트 결과(`evaluation.top1_diagnosis.gate_half`, stage G2-gate)를 gate.py 형식으로 바꾼다.

    통과 여부는 `regression.pass`만 본다. 사유에는 기존396 Top1 정답 수와 분모를 적고, 후보 핀은 `pins`로 넘긴다.
    """
    passed = (d.get("regression") or {}).get("pass")
    rates = (d.get("gate") or {}).get("rates") or {}
    if not isinstance(passed, bool) or not all(isinstance(rates.get(k), dict) for k in ("candidate", "production", "v3")):
        raise ValueError("G2-gate 결과에 regression.pass(true/false)와 gate.rates(candidate·production·v3)가 있어야 한다")
    reason = (
        f"G2 게이트 절반 기존396 Top1 후보 {rates['candidate'].get('correct')} / Production {rates['production'].get('correct')}"
        f" / v3 {rates['v3'].get('correct')} (분모 {rates['candidate'].get('total')}), 규칙 {str(d.get('rules_sha256', ''))[:8]}"
    )
    pins = ((d.get("inputs") or {}).get("model_pins") or {}).get("candidate")
    if not isinstance(pins, dict) or not all(isinstance(pins.get(f), str) for f in MODEL_FILES):
        raise ValueError("G2-gate 결과에 후보 핀(inputs.model_pins.candidate의 세 파일 SHA)이 있어야 한다")
    return {"passed": passed, "reason": reason, "pins": pins}


def check_gate(gate_json: Path | None) -> dict | None:
    """gate.py 결과(또는 G2-gate 결과)를 읽어 통과면 그 dict를 돌려주고, 실패면 RegisterError, 형식이 아니면 ValueError를 낸다."""
    if gate_json is None:
        return None
    d = json.loads(gate_json.read_text(encoding="utf-8"))
    if isinstance(d, dict) and d.get("stage") == "G2-gate":
        d = _g2_gate(d)
    if not isinstance(d, dict) or not isinstance(d.get("passed"), bool):
        raise ValueError(f"{gate_json}: gate.py 결과 형식이 아니다(passed가 true/false인 객체여야 한다)")
    if not d["passed"]:
        raise RegisterError(f"게이트 실패: {d.get('reason', '사유 없음')}")
    return d


def check_detector_gate(run_dir: Path, score_v1: Path, g1: Path, exceptions: Path) -> dict:
    """탐지 모델 등록 게이트. 셋 중 하나라도 없거나 미달이면 RegisterError다.

    - 1차 기준 C2·C3: `score_v1`에서 1차 격자 구성(DETECTOR_C2C3_ROW, 상한은 detector.json 값)의 행이 통과한다.
    - G1: 크롭 분류 게이트가 통과했고, 그 측정이 올릴 파일로 한 것이다(모델 SHA, detector.json).
    - 예외 기록: 사전 고정 기준에 못 미친 항목마다 수치와 승인자가 적혀 있다. 승인 없는 예외로는 등록하지 않는다.
    """
    for path in (run_dir / "detector.json", score_v1, g1, exceptions):
        if not path.is_file():
            raise RegisterError(f"탐지 게이트 입력이 없다: {path}")
    detector = json.loads((run_dir / "detector.json").read_text(encoding="utf-8"))
    rows = [r for r in json.loads(score_v1.read_text(encoding="utf-8"))
            if all(r.get(k) == v for k, v in DETECTOR_C2C3_ROW.items()) and r.get("cap") == detector["max_boxes"]]
    if len(rows) != 1:
        raise RegisterError(f"1차 채점에 {DETECTOR_C2C3_ROW}·상한 {detector['max_boxes']} 행이 하나가 아니다({len(rows)}개)")
    row = rows[0]
    if not (row["recall"] >= DETECTOR_C2_RECALL and row["over_mean"] <= DETECTOR_C3_OVER_MEAN and row["over3_frac"] <= DETECTOR_C3_OVER3):
        raise RegisterError(f"1차 기준 C2·C3 미달: 재현율 {row['recall']}, 과검출 {row['over_mean']}, 3개 이상 {row['over3_frac']}")
    result = json.loads(g1.read_text(encoding="utf-8"))
    gate = result.get("g1") or {}
    if gate.get("passed") is not True:
        raise RegisterError(f"G1 미달: {json.dumps(gate, ensure_ascii=False)}")
    pins = result.get("pins") or {}
    def without_margin(d: dict) -> dict:  # 여백은 G1이 고른 값으로 바뀌므로 따로 본다. source는 탐지 매개변수가 아니다
        return {k: v for k, v in d.items() if k not in ("crop_margin", "source")}

    if pins.get("detector_model_sha256") != _sha256(run_dir / "model.onnx") or without_margin(
        pins.get("detector_json") or {}
    ) != without_margin(detector):
        raise RegisterError("G1을 잰 탐지 모델·detector.json이 올릴 파일과 다르다")
    if detector.get("crop_margin") != gate.get("chosen_margin"):
        raise RegisterError(f"detector.json의 crop_margin({detector.get('crop_margin')})이 G1이 고른 여백({gate.get('chosen_margin')})과 다르다")
    items = (json.loads(exceptions.read_text(encoding="utf-8")).get("exceptions")) or []
    # 어떤 예외가 있어야 하는지는 기록 파일이 아니라 측정값이 정한다. 미달 항목을 기록에서 지워 통과시키지 못하게 한다
    measured = result.get("detection") or {}
    needed = {"C4"}
    if measured["iou_recall"] < DETECTOR_C2_RECALL:
        needed.add("C2-serving")
    if measured["multi_box_share_m2"] > DETECTOR_M2_MULTI_BOX:
        needed.add("M2")
    approved = {e.get("criterion") for e in items if str(e.get("approved_by") or "").strip()}
    if needed - approved:
        raise RegisterError(f"승인된 예외 기록이 없는 기준 미달이 있다: {sorted(needed - approved)}")
    items = [e for e in items if e.get("criterion") in needed]
    reason = (f"C2 {row['recall']}·C3 {row['over_mean']}/{row['over3_frac']}(1차 격자 P0), G1 크롭 top3 "
              f"{gate['crop_by_margin'][format(gate['chosen_margin'], '.2f')]['top3']} 대 전체 {gate['whole']['top3']}, "
              f"기준 예외 {len(items)}건({', '.join(str(e.get('criterion')) for e in items)})")
    return {"passed": True, "reason": reason}


def parse_tags(items: list[str]) -> dict[str, str]:
    """`KEY=VALUE` 목록을 버전 태그로 바꾼다. 형식 오류·중복·예약 키는 ValueError다."""
    tags: dict[str, str] = {}
    for item in items:
        key, sep, value = item.partition("=")
        key = key.strip()
        if not sep or not key or not value:
            raise ValueError(f"--tag는 KEY=VALUE 형식이어야 한다: {item!r}")
        if not TAG_KEY.fullmatch(key):
            raise ValueError(f"--tag 키는 영숫자·_·-·.·공백·/만 250자 이하로 쓴다: {key!r}")
        if len(value) > TAG_VALUE_MAX:
            raise ValueError(f"--tag 값이 {TAG_VALUE_MAX}자를 넘는다: {key}")
        if key in RESERVED_TAGS:
            raise ValueError(f"--tag로 예약 태그를 바꿀 수 없다: {key}")
        if key in tags:
            raise ValueError(f"--tag 키가 중복된다: {key}")
        tags[key] = value
    return tags


def _sha256(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def check_pins(run_dir: Path, gate: dict | None) -> None:
    """게이트가 후보 핀(세 파일 SHA)을 주면 올릴 폴더의 파일과 같은지 본다. 다르면 다른 모델을 올리는 것이므로 RegisterError다."""
    pins = (gate or {}).get("pins")
    if not pins:
        return
    for name in MODEL_FILES:
        path = run_dir / name
        if name not in pins or not path.is_file() or _sha256(path) != pins[name]:
            raise RegisterError(f"게이트 후보 핀과 {run_dir}의 {name}이 다르다")


def log_run_dir(run_dir: Path, experiment: str, model_files: tuple[str, ...] = MODEL_FILES) -> str:
    """로컬 산출물 폴더를 MLflow run으로 올린다. 돌려주는 값은 run_id."""
    import mlflow
    import yaml

    missing = [f for f in model_files if not (run_dir / f).exists()]
    if missing:
        raise RegisterError(f"{run_dir}에 모델 파일이 없다: {missing}")
    result = json.loads((run_dir / "result.json").read_text(encoding="utf-8")) if (run_dir / "result.json").exists() else {}
    cfg = yaml.safe_load((run_dir / "config.yaml").read_text(encoding="utf-8")) if (run_dir / "config.yaml").exists() else {}
    mlflow.set_experiment(experiment)
    with mlflow.start_run(run_name=result.get("name") or run_dir.name) as run:
        mlflow.log_params({k: v for k, v in (cfg or {}).items() if k != "name"})
        mlflow.set_tags({"dataset_version": result.get("dataset_version") or "", "source": f"run-dir:{run_dir}"})
        metrics = {k: result[k] for k in ("best_val_top1", "test_top1", "test_top5", "onnx_max_abs_diff") if isinstance(result.get(k), (int, float))}
        if metrics:
            mlflow.log_metrics(metrics)
        for f in RUN_FILES:
            if (run_dir / f).exists():
                mlflow.log_artifact(str(run_dir / f))
        for f in model_files:
            mlflow.log_artifact(str(run_dir / f), artifact_path="model")
        return run.info.run_id


def register(
    run_id: str,
    name: str = MODEL_NAME,
    stage: str = STAGE,
    gate: dict | None = None,
    tags: dict[str, str] | None = None,
    evidence: list[Path] | None = None,
) -> tuple[str, str]:
    """`runs:/<run_id>/model`을 새 버전으로 등록하고 stage를 바꾼다. (버전, stage)를 돌려준다."""
    import mlflow
    from mlflow import MlflowClient

    client = MlflowClient()
    # MLflow 3의 `runs:/<id>/model`은 LoggedModel을 요구한다. log_artifact로 올린 폴더는 LoggedModel이 아니므로
    # run의 아티팩트 URI로 직접 버전을 만든다(파일 세 개가 그대로 모델 버전의 source가 된다).
    source = f"{client.get_run(run_id).info.artifact_uri.rstrip('/')}/model"
    if not client.list_artifacts(run_id, "model"):
        raise FileNotFoundError(f"run {run_id}에 model/ 아티팩트가 없습니다")
    for path in evidence or []:  # 판정 근거 파일. 버전을 만들기 전에 올려 근거 없는 버전이 생기지 않게 한다
        client.log_artifact(run_id, str(path), artifact_path="evidence")
    try:
        client.get_registered_model(name)
    except mlflow.exceptions.MlflowException:
        client.create_registered_model(name)
    mv = client.create_model_version(name, source=source, run_id=run_id)
    client.transition_model_version_stage(name, mv.version, stage, archive_existing_versions=False)
    client.set_model_version_tag(name, mv.version, "registered_by", "ml/registry/register.py")
    # 게이트 결과를 버전에 남긴다(REQ-ADMIN-12: 교체 판단 이유가 기록에 남는다). 게이트 없이 등록했으면 그 사실도 남긴다.
    client.set_model_version_tag(name, mv.version, "gate_passed", str(gate["passed"]).lower() if gate else "not_checked")
    client.set_model_version_tag(name, mv.version, "gate_reason", str(gate.get("reason", "")) if gate else "--gate-json 없이 등록")
    for key, value in (tags or {}).items():
        client.set_model_version_tag(name, mv.version, key, value)
    return str(mv.version), stage


def main(argv: list[str] | None = None) -> int:
    # MLflow가 run 종료 때 이모지가 든 안내문을 stdout에 찍는다. 한국어 Windows 콘솔(cp949)에서는 그 출력이
    # UnicodeEncodeError가 되어 등록이 중간에 끊기므로, 인코딩 불가 문자는 치환해서 찍는다.
    if hasattr(sys.stdout, "reconfigure") and (getattr(sys.stdout, "encoding", "") or "").lower().replace("-", "") != "utf8":
        sys.stdout.reconfigure(errors="replace")
    p = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    src = p.add_mutually_exclusive_group(required=True)
    src.add_argument("--run-dir", type=Path, help="학습 산출물 폴더(model.onnx·classes.json·preprocess.json 포함)")
    src.add_argument("--run-id", help="이미 MLflow에 있는 run id(model/ 아티팩트 포함)")
    p.add_argument("--gate-json", type=Path, help="gate.py 결과. passed가 false면 등록하지 않는다")
    p.add_argument("--kind", choices=("classifier", "detector"), default="classifier",
                   help="detector면 model.onnx·detector.json을 nyamnyam-vision-detector로 올린다. --run-dir와 게이트 입력 셋이 필수다")
    p.add_argument("--score-v1", type=Path, help="detector 전용. 1차 채점 결과(C2·C3 행)")
    p.add_argument("--g1", type=Path, help="detector 전용. 크롭 분류 게이트 결과(g1.py)")
    p.add_argument("--exceptions", type=Path, help="detector 전용. 기준 예외 기록(승인자 포함)")
    p.add_argument("--experiment")
    p.add_argument("--name")
    p.add_argument("--tag", action="append", default=[], metavar="KEY=VALUE", help="모델 버전 태그. 여러 번 쓴다")
    p.add_argument("--evidence", action="append", default=[], type=Path, metavar="PATH",
                   help="판정 근거 파일. run의 evidence/ 아래에 올린다. 여러 번 쓴다")
    a = p.parse_args(argv)
    detector = a.kind == "detector"
    a.name = a.name or (DETECTOR_NAME if detector else MODEL_NAME)
    a.experiment = a.experiment or ("vision-detector" if detector else "vision-classifier")
    uri = os.environ.get("MLFLOW_TRACKING_URI")
    if not uri:
        print("입력 오류: MLFLOW_TRACKING_URI가 필요하다", file=sys.stderr)
        return 2
    if (a.name == DETECTOR_NAME) != detector:
        # 탐지 모델 이름으로 올리는 길은 --kind detector 하나뿐이다. --run-id나 분류 게이트로는 탐지 게이트를 건너뛰게 된다
        print(f"입력 오류: {DETECTOR_NAME} 이름은 --kind detector로만 쓰고, --kind detector는 그 이름으로만 등록한다", file=sys.stderr)
        return 2
    if detector and (a.run_dir is None or a.gate_json or not (a.score_v1 and a.g1 and a.exceptions)):
        print("입력 오류: --kind detector는 --run-dir, --score-v1, --g1, --exceptions가 모두 필요하고 --gate-json은 받지 않는다", file=sys.stderr)
        return 2
    try:
        if detector:
            gate = check_detector_gate(a.run_dir, a.score_v1, a.g1, a.exceptions)
            a.evidence = [*a.evidence, a.score_v1, a.g1, a.exceptions]
        else:
            gate = check_gate(a.gate_json)
    except RegisterError as e:
        print(f"거부: {e}", file=sys.stderr)
        return 1
    except (OSError, ValueError, KeyError, TypeError) as e:  # JSONDecodeError는 ValueError의 하위
        print(f"입력 오류: {e}", file=sys.stderr)
        return 2
    # MLflow에 손대기 전에 태그·근거 파일·후보 핀을 모두 확인한다.
    try:
        tags = parse_tags(a.tag)
        missing = [str(p) for p in a.evidence if not p.is_file()]
        if missing:
            raise ValueError(f"--evidence 파일이 없다: {missing}")
        if a.run_dir is not None:
            check_pins(a.run_dir, gate)
        elif gate and gate.get("pins"):
            raise ValueError("후보 핀이 있는 게이트 결과는 --run-dir로만 등록한다(올릴 파일을 대조해야 한다)")
    except (OSError, RegisterError, ValueError) as e:
        print(f"입력 오류: {e}", file=sys.stderr)
        return 2
    run_id = a.run_id
    try:
        import mlflow

        mlflow.set_tracking_uri(uri)
        if run_id is None:
            run_id = log_run_dir(a.run_dir, a.experiment, DETECTOR_FILES if detector else MODEL_FILES)
            print(f"run 업로드 완료: {run_id}", file=sys.stderr)
        version, stage = register(run_id, a.name, gate=gate, tags=tags, evidence=a.evidence)
    except RegisterError as e:
        print(f"입력 오류: {e}", file=sys.stderr)
        return 2
    except Exception as e:  # noqa: BLE001 - 서버 오류를 종료 코드로 알린다
        print(f"MLflow 오류: {type(e).__name__}: {e}", file=sys.stderr)
        if run_id and not a.run_id:
            if detector or (gate and gate.get("pins")):  # 핀 있는 게이트와 탐지 게이트는 --run-id를 받지 않는다(637 리뷰 F2)
                print(f"run {run_id}은 올라갔다. 핀 대조가 필요하므로 `--run-dir`로 다시 돌리고, 남은 run {run_id}은 MLflow에서 지운다.",
                      file=sys.stderr)
            else:
                print(f"run {run_id}은 올라갔으므로 다시 돌릴 때는 `--run-id {run_id}`로 등록만 재시도한다(중복 run 방지).", file=sys.stderr)
        return 2
    print(f"등록됨: {a.name} v{version} → {stage} (run {run_id}). Production 승격은 사람이 한다.")
    return 0


if __name__ == "__main__":
    sys.exit(main())

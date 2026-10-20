"""분류기를 MLflow 레지스트리 `nyamnyam-vision`에 등록하고 Staging으로 둔다(S15P31E101-88, ADR-11, REQ-ADMIN-12·13).

    # 서버 없이 학습한 로컬 산출물 폴더를 run으로 올리고 등록
    python ml/registry/register.py --run-dir C:/aihub/runs/convnext_t_384 --gate-json C:/aihub/evals/gate.json

    # 이미 MLflow에 있는 run의 model/ 아티팩트를 등록
    python ml/registry/register.py --run-id <run_id> --gate-json ...

`MLFLOW_TRACKING_URI`가 필요하다. `--gate-json`의 `passed`가 false면 등록하지 않는다(게이트 통과 모델만 교체 후보).
Production 승격은 하지 않는다. 사람이 MLflow UI나 관리자 웹에서 승인한다(REQ-ADMIN-13).
종료 코드: 0 등록됨, 1 게이트 실패로 거부, 2 입력·서버 오류.
"""

from __future__ import annotations

import argparse
import json
import os
import sys
from pathlib import Path

MODEL_NAME = "nyamnyam-vision"
STAGE = "Staging"
MODEL_FILES = ("model.onnx", "classes.json", "preprocess.json")
RUN_FILES = ("config.yaml", "result.json", "history.json")


class RegisterError(RuntimeError):
    pass


def check_gate(gate_json: Path | None) -> dict | None:
    """gate.py 결과를 읽어 통과면 그 dict를 돌려주고, 실패면 RegisterError, 형식이 아니면 ValueError를 낸다."""
    if gate_json is None:
        return None
    d = json.loads(gate_json.read_text(encoding="utf-8"))
    if not isinstance(d, dict) or not isinstance(d.get("passed"), bool):
        raise ValueError(f"{gate_json}: gate.py 결과 형식이 아니다(passed가 true/false인 객체여야 한다)")
    if not d["passed"]:
        raise RegisterError(f"게이트 실패: {d.get('reason', '사유 없음')}")
    return d


def log_run_dir(run_dir: Path, experiment: str) -> str:
    """로컬 산출물 폴더를 MLflow run으로 올린다. 돌려주는 값은 run_id."""
    import mlflow
    import yaml

    missing = [f for f in MODEL_FILES if not (run_dir / f).exists()]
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
        for f in MODEL_FILES:
            mlflow.log_artifact(str(run_dir / f), artifact_path="model")
        return run.info.run_id


def register(run_id: str, name: str = MODEL_NAME, stage: str = STAGE, gate: dict | None = None) -> tuple[str, str]:
    """`runs:/<run_id>/model`을 새 버전으로 등록하고 stage를 바꾼다. (버전, stage)를 돌려준다."""
    import mlflow
    from mlflow import MlflowClient

    client = MlflowClient()
    # MLflow 3의 `runs:/<id>/model`은 LoggedModel을 요구한다. log_artifact로 올린 폴더는 LoggedModel이 아니므로
    # run의 아티팩트 URI로 직접 버전을 만든다(파일 세 개가 그대로 모델 버전의 source가 된다).
    source = f"{client.get_run(run_id).info.artifact_uri.rstrip('/')}/model"
    if not client.list_artifacts(run_id, "model"):
        raise FileNotFoundError(f"run {run_id}에 model/ 아티팩트가 없습니다")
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
    p.add_argument("--experiment", default="vision-classifier")
    p.add_argument("--name", default=MODEL_NAME)
    a = p.parse_args(argv)
    uri = os.environ.get("MLFLOW_TRACKING_URI")
    if not uri:
        print("입력 오류: MLFLOW_TRACKING_URI가 필요하다", file=sys.stderr)
        return 2
    try:
        gate = check_gate(a.gate_json)
    except RegisterError as e:
        print(f"거부: {e}", file=sys.stderr)
        return 1
    except (OSError, ValueError) as e:  # JSONDecodeError는 ValueError의 하위
        print(f"입력 오류: {e}", file=sys.stderr)
        return 2
    run_id = a.run_id
    try:
        import mlflow

        mlflow.set_tracking_uri(uri)
        if run_id is None:
            run_id = log_run_dir(a.run_dir, a.experiment)
            print(f"run 업로드 완료: {run_id}", file=sys.stderr)
        version, stage = register(run_id, a.name, gate=gate)
    except RegisterError as e:
        print(f"입력 오류: {e}", file=sys.stderr)
        return 2
    except Exception as e:  # noqa: BLE001 - 서버 오류를 종료 코드로 알린다
        print(f"MLflow 오류: {type(e).__name__}: {e}", file=sys.stderr)
        if run_id and not a.run_id:
            print(f"run {run_id}은 올라갔으므로 다시 돌릴 때는 `--run-id {run_id}`로 등록만 재시도한다(중복 run 방지).", file=sys.stderr)
        return 2
    print(f"등록됨: {a.name} v{version} → {stage} (run {run_id}). Production 승격은 사람이 한다.")
    return 0


if __name__ == "__main__":
    sys.exit(main())

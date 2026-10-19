"""품질 게이트(ADR-11, REQ-ADMIN-11·12): 새 모델의 test top-1이 현재 Production 이상이면 통과.

    python ml/evaluation/gate.py --new C:/aihub/runs/convnext_t_384/result.json [--production <result.json>] [--out gate.json]

현재 Production은 `--production` 파일, 또는 `MLFLOW_TRACKING_URI`가 있으면 레지스트리 `nyamnyam-vision`의 Production 버전
run에서 읽는다(지표 `test_top1`, 태그 `dataset_version`). 둘 다 없으면 첫 등록으로 보고 통과한다.
같은 평가 데이터로 비교해야 하므로 `dataset_version`이 다르면 실패한다.

종료 코드: 0 통과, 1 실패, 2 입력 오류.
"""

from __future__ import annotations

import argparse
import json
import os
import sys
from dataclasses import asdict, dataclass
from pathlib import Path

MODEL_NAME = "nyamnyam-vision"
PRODUCTION_STAGE = "Production"


@dataclass
class Candidate:
    top1: float
    dataset_version: str | None
    source: str


@dataclass
class Decision:
    passed: bool
    reason: str
    new: Candidate
    production: Candidate | None


def decide(new: Candidate, production: Candidate | None) -> Decision:
    if production is None:
        return Decision(True, "현재 Production 모델이 없다(첫 등록). 통과", new, None)
    if new.dataset_version != production.dataset_version:
        return Decision(False, f"평가 데이터가 다르다(새 {new.dataset_version!r}, 현재 {production.dataset_version!r}). 비교 불가", new, production)
    if new.top1 >= production.top1:
        return Decision(True, f"새 top-1 {new.top1:.4f} ≥ 현재 {production.top1:.4f}. 통과", new, production)
    return Decision(False, f"새 top-1 {new.top1:.4f} < 현재 {production.top1:.4f}. 실패", new, production)


def load_result(path: Path, source: str) -> Candidate:
    d = json.loads(Path(path).read_text(encoding="utf-8"))
    if "test_top1" not in d:
        raise ValueError(f"{path}: test_top1이 없다")
    return Candidate(float(d["test_top1"]), d.get("dataset_version"), source)


def load_production_from_mlflow(uri: str) -> Candidate | None:
    """레지스트리의 Production 버전 run에서 지표를 읽는다.

    등록 모델이 없을 때(RESOURCE_DOES_NOT_EXIST)만 None(첫 등록)이다. 서버에 닿지 못하거나 다른 오류면 ValueError를 올려
    호출자가 종료 코드 2로 끝내게 한다. 장애를 "첫 등록 통과"로 오인하면 비교 없이 등록되는 사고가 난다(REQ-ADMIN-12).
    """
    # 서버가 죽어 있을 때 오래 멈추지 않게 한다(ai/app/model_loader.py와 같은 값)
    os.environ.setdefault("MLFLOW_HTTP_REQUEST_MAX_RETRIES", "0")
    os.environ.setdefault("MLFLOW_HTTP_REQUEST_TIMEOUT", "5")
    import mlflow
    from mlflow import MlflowClient

    client = MlflowClient(tracking_uri=uri, registry_uri=uri)
    try:
        versions = client.get_latest_versions(MODEL_NAME, stages=[PRODUCTION_STAGE])
    except mlflow.exceptions.MlflowException as e:
        if getattr(e, "error_code", None) == "RESOURCE_DOES_NOT_EXIST":
            return None
        raise ValueError(f"MLflow 레지스트리 조회 실패({uri}): {e}") from e
    except Exception as e:  # noqa: BLE001 - 연결 거부 등 전송 계층 오류
        raise ValueError(f"MLflow 서버에 닿지 못했다({uri}): {e}") from e
    if not versions:
        return None
    run = client.get_run(versions[0].run_id)
    top1 = run.data.metrics.get("test_top1")
    if top1 is None:
        raise ValueError(f"Production 버전 {versions[0].version}의 run에 test_top1 지표가 없다")
    return Candidate(float(top1), run.data.tags.get("dataset_version"), f"mlflow:{MODEL_NAME}/{versions[0].version}")


def main(argv: list[str] | None = None) -> int:
    p = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    p.add_argument("--new", required=True, type=Path, help="새 모델의 result.json")
    p.add_argument("--production", type=Path, help="현재 Production 모델의 result.json. 없으면 MLflow 레지스트리에서 찾는다")
    p.add_argument("--out", type=Path, help="판정 JSON 저장 경로")
    a = p.parse_args(argv)
    try:
        new = load_result(a.new, f"file:{a.new}")
        if a.production is not None:
            production: Candidate | None = load_result(a.production, f"file:{a.production}")
        elif os.environ.get("MLFLOW_TRACKING_URI"):
            production = load_production_from_mlflow(os.environ["MLFLOW_TRACKING_URI"])
        else:
            production = None
    except (OSError, ValueError, json.JSONDecodeError) as e:
        print(f"입력 오류: {e}", file=sys.stderr)
        return 2
    d = decide(new, production)
    print(("통과" if d.passed else "실패") + ": " + d.reason)
    if a.out:
        a.out.parent.mkdir(parents=True, exist_ok=True)
        a.out.write_text(json.dumps(asdict(d), ensure_ascii=False, indent=1), encoding="utf-8")
    return 0 if d.passed else 1


if __name__ == "__main__":
    sys.exit(main())

"""register.py --kind detector: 탐지 모델 등록 게이트(S15P31E101-661). MLflow sqlite 백엔드, 서버 없음."""

from __future__ import annotations

import hashlib
import json
import shutil
from pathlib import Path

import pytest

import register

FIXTURE = Path(__file__).resolve().parents[3] / "ai" / "tests" / "fixtures" / "vision_detector"


def _inputs(tmp: Path, *, recall=0.9033, over_mean=0.798, over3=0.0833, g1_passed=True, approved_by="orchestrator", margin=0.0,
            iou_recall=0.92, multi_box=0.05, criteria=("C4",)) -> list[str]:
    run = tmp / "run"
    if run.exists():
        shutil.rmtree(run)
    shutil.copytree(FIXTURE, run)
    detector = json.loads((run / "detector.json").read_text(encoding="utf-8"))
    score = tmp / "score-v1.json"
    score.write_text(json.dumps([
        {"model": "vit32-fp32", "thr": 0.1, "post": "P0", "cap": detector["max_boxes"], "recall": recall, "over_mean": over_mean, "over3_frac": over3},
        {"model": "vit32-fp32", "thr": 0.1, "post": "P0", "cap": 99, "recall": 0.99, "over_mean": 0.1, "over3_frac": 0.0},
        {"model": "vit32-int8", "thr": 0.1, "post": "P0", "cap": detector["max_boxes"], "recall": 0.99, "over_mean": 0.1, "over3_frac": 0.0},
    ]), encoding="utf-8")
    g1 = tmp / "g1.json"
    g1.write_text(json.dumps({
        "pins": {"detector_model_sha256": hashlib.sha256((run / "model.onnx").read_bytes()).hexdigest(), "detector_json": detector},
        "detection": {"iou_recall": iou_recall, "multi_box_share_m2": multi_box},
        "g1": {"passed": g1_passed, "chosen_margin": margin, "whole": {"top1": 0.8, "top3": 0.9},
               "crop_by_margin": {"0.00": {"top1": 0.8, "top3": 0.9}, "0.05": {"top1": 0.8, "top3": 0.9}}},
    }), encoding="utf-8")
    exc = tmp / "exceptions.json"
    exc.write_text(json.dumps({"exceptions": [{"criterion": c, "measured": "-", "approved_by": approved_by} for c in criteria]}),
                   encoding="utf-8")
    return ["--kind", "detector", "--run-dir", str(run), "--score-v1", str(score), "--g1", str(g1), "--exceptions", str(exc)]


@pytest.fixture
def mlflow_db(tmp_path: Path, monkeypatch) -> Path:
    monkeypatch.chdir(tmp_path)
    monkeypatch.setenv("MLFLOW_TRACKING_URI", f"sqlite:///{(tmp_path / 'mlflow.db').as_posix()}")
    return tmp_path / "mlflow.db"


def test_registers_detector_kind(tmp_path: Path, mlflow_db, capsys):
    import mlflow
    from mlflow import MlflowClient

    assert register.main(_inputs(tmp_path)) == 0
    assert "등록됨: nyamnyam-vision-detector v1 → Staging" in capsys.readouterr().out
    client = MlflowClient()
    mv = client.get_latest_versions("nyamnyam-vision-detector", stages=["Staging"])[0]
    assert mv.tags["gate_passed"] == "true" and "기준 예외 1건(C4)" in mv.tags["gate_reason"]
    local = Path(mlflow.artifacts.download_artifacts("models:/nyamnyam-vision-detector/1", dst_path=str(tmp_path / "dl")))
    assert sorted(p.name for p in local.iterdir()) == ["detector.json", "model.onnx"]
    assert sorted(a.path for a in client.list_artifacts(mv.run_id, "evidence")) == [
        "evidence/exceptions.json", "evidence/g1.json", "evidence/score-v1.json"]
    assert not client.search_registered_models(filter_string="name = 'nyamnyam-vision'")  # 분류 모델 이름은 건드리지 않는다


@pytest.mark.parametrize("broken", [
    {"recall": 0.84}, {"over_mean": 1.01}, {"over3": 0.11}, {"g1_passed": False}, {"approved_by": ""},
    {"iou_recall": 0.77},  # 서빙 구성의 재현율 미달인데 C2-serving 예외 기록이 없다(기록에서 지워도 통과하지 못한다)
    {"multi_box": 0.11},  # M2 미달인데 예외 기록이 없다
    {"criteria": ()},
])
def test_detector_gate_requires_c2c3_g1_and_exception_record(tmp_path: Path, mlflow_db, capsys, broken):
    assert register.main(_inputs(tmp_path, **broken)) == 1
    assert "거부" in capsys.readouterr().err
    assert not mlflow_db.exists()  # 게이트에서 막혀 MLflow에 손대지 않았다


def test_detector_gate_rejects_missing_inputs_and_other_files(tmp_path: Path, mlflow_db, capsys):
    args = _inputs(tmp_path)
    Path(args[args.index("--exceptions") + 1]).unlink()
    assert register.main(args) == 1

    args = _inputs(tmp_path)
    run = Path(args[args.index("--run-dir") + 1])
    detector = json.loads((run / "detector.json").read_text(encoding="utf-8"))
    (run / "detector.json").write_text(json.dumps({**detector, "threshold": 0.3}), encoding="utf-8")  # G1을 잰 설정과 다르다
    assert register.main(args) == 1

    args = _inputs(tmp_path, margin=0.05)  # G1이 고른 여백이 detector.json(0.0)과 다르다
    assert register.main(args) == 1
    assert register.main(["--kind", "detector", "--run-dir", str(run)]) == 2
    assert not mlflow_db.exists()


def test_measured_shortfalls_pass_only_with_their_approved_exceptions(tmp_path: Path, mlflow_db):
    args = _inputs(tmp_path, iou_recall=0.77, multi_box=0.11, criteria=("C4", "C2-serving", "M2"))
    assert register.main(args) == 0


def test_detector_name_cannot_bypass_the_gate(tmp_path: Path, mlflow_db, capsys):
    args = _inputs(tmp_path)
    run = args[args.index("--run-dir") + 1]
    assert register.main(["--run-id", "0" * 32, "--name", "nyamnyam-vision-detector"]) == 2  # 분류 경로로 탐지 이름 등록
    assert register.main(["--run-dir", run, "--name", "nyamnyam-vision-detector"]) == 2
    assert register.main([*args, "--name", "nyamnyam-vision"]) == 2  # 탐지 모델을 분류 모델 이름으로 등록
    assert "--kind detector" in capsys.readouterr().err
    assert not mlflow_db.exists()

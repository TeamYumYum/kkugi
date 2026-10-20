"""register.py: 게이트 거부와 로컬 run 폴더 등록(MLflow sqlite 백엔드, 서버 없음)."""

from __future__ import annotations

import json
import shutil
from pathlib import Path

import pytest

import register

FIXTURE = Path(__file__).resolve().parents[3] / "ai" / "tests" / "fixtures" / "vision_model"


def _run_dir(tmp: Path) -> Path:
    d = tmp / "run"
    shutil.copytree(FIXTURE, d)
    (d / "result.json").write_text(json.dumps({"name": "tiny", "test_top1": 0.5, "test_top5": 0.9, "best_val_top1": 0.5,
                                               "onnx_max_abs_diff": 1e-6, "dataset_version": "test-v0"}), encoding="utf-8")
    (d / "config.yaml").write_text("model: const\nimg_size: 64\n", encoding="utf-8")
    (d / "history.json").write_text("[]", encoding="utf-8")
    return d


def test_register_refuses_failed_gate(tmp_path: Path, monkeypatch, capsys):
    monkeypatch.chdir(tmp_path)
    monkeypatch.setenv("MLFLOW_TRACKING_URI", f"sqlite:///{(tmp_path / 'mlflow.db').as_posix()}")
    gate = tmp_path / "gate.json"
    gate.write_text(json.dumps({"passed": False, "reason": "새 top-1 0.80 < 현재 0.81"}), encoding="utf-8")
    assert register.main(["--run-dir", str(_run_dir(tmp_path)), "--gate-json", str(gate)]) == 1
    assert "거부" in capsys.readouterr().err
    assert not (tmp_path / "mlflow.db").exists()  # 게이트에서 막혀 MLflow에 손대지 않았다


def test_register_rejects_malformed_gate(tmp_path: Path, monkeypatch, capsys):
    """gate.json이 객체가 아니거나 passed가 bool이 아니면 거부(1)가 아니라 입력 오류(2)다."""
    monkeypatch.chdir(tmp_path)
    monkeypatch.setenv("MLFLOW_TRACKING_URI", f"sqlite:///{(tmp_path / 'mlflow.db').as_posix()}")
    run = _run_dir(tmp_path)
    for body in ("[]", "null", '{"passed": "false"}'):
        gate = tmp_path / "gate.json"
        gate.write_text(body, encoding="utf-8")
        assert register.main(["--run-dir", str(run), "--gate-json", str(gate)]) == 2, body
        assert "입력 오류" in capsys.readouterr().err
    assert not (tmp_path / "mlflow.db").exists()


def test_register_requires_tracking_uri(tmp_path: Path, monkeypatch):
    monkeypatch.delenv("MLFLOW_TRACKING_URI", raising=False)
    assert register.main(["--run-dir", str(_run_dir(tmp_path))]) == 2


def test_register_local_run_dir_logs_model_folder(tmp_path: Path, monkeypatch, capsys):
    """sqlite 백엔드로 run 생성 → model/ 아래 세 파일 → 모델 버전 1 Staging."""
    import mlflow
    from mlflow import MlflowClient

    # MLflow 3은 파일 저장소를 막으므로 sqlite 백엔드를 쓴다. 아티팩트는 cwd의 ./mlruns에 가므로 tmp로 옮긴다
    monkeypatch.chdir(tmp_path)
    monkeypatch.setenv("MLFLOW_TRACKING_URI", f"sqlite:///{(tmp_path / 'mlflow.db').as_posix()}")
    gate = tmp_path / "gate.json"
    gate.write_text(json.dumps({"passed": True, "reason": "첫 등록"}), encoding="utf-8")
    assert register.main(["--run-dir", str(_run_dir(tmp_path)), "--gate-json", str(gate), "--name", "test-vision"]) == 0
    out = capsys.readouterr().out
    assert "등록됨: test-vision v1 → Staging" in out

    client = MlflowClient()
    mv = client.get_latest_versions("test-vision", stages=["Staging"])[0]
    assert str(mv.version) == "1"
    run = client.get_run(mv.run_id)
    assert run.data.metrics["test_top1"] == 0.5 and run.data.tags["dataset_version"] == "test-v0"
    assert mv.tags["gate_passed"] == "true" and mv.tags["gate_reason"] == "첫 등록"
    local = Path(mlflow.artifacts.download_artifacts(f"models:/test-vision/1", dst_path=str(tmp_path / "dl")))
    assert sorted(p.name for p in local.iterdir()) == ["classes.json", "model.onnx", "preprocess.json"]

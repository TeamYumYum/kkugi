"""register.py: G2 회귀 게이트 결과, 버전 태그, 근거 파일, 후보 핀 대조(S15P31E101-637, MLflow sqlite 백엔드, 서버 없음)."""

from __future__ import annotations

import hashlib
import json
import shutil
from pathlib import Path

import pytest

import register

FIXTURE = Path(__file__).resolve().parents[3] / "ai" / "tests" / "fixtures" / "vision_model"


def _sha(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def _run_dir(tmp: Path) -> Path:
    d = tmp / "run"
    shutil.copytree(FIXTURE, d)
    (d / "result.json").write_text(json.dumps({"name": "tiny", "dataset_version": "test-v0"}), encoding="utf-8")
    (d / "config.yaml").write_text("model: const\nimg_size: 64\n", encoding="utf-8")
    return d


def _g2_gate(tmp: Path, run: Path, passed: bool = True, pins: dict | None = None) -> Path:
    """`evaluation.top1_diagnosis.gate_half` 출력과 같은 모양의 G2-gate 결과."""
    gate = tmp / "gate.json"
    rates = {
        "candidate": {"correct": 2440, "precision": "INT8", "total": 2663},
        "production": {"correct": 2417, "precision": "FP32", "total": 2663},
        "v3": {"correct": 2303, "precision": "FP32", "total": 2663},
    }
    if pins is None:
        pins = {f: _sha(run / f) for f in register.MODEL_FILES}
    gate.write_text(json.dumps({
        "stage": "G2-gate",
        "rules_sha256": "8001b127a227c11ca55e84e98439de8f76bf769c167751a2c6c9d4bbbc9b4d59",
        "gate": {"rates": rates},
        "regression": {"pass": passed, "ge_v3": passed, "ge_production": passed},
        "inputs": {"model_pins": {"candidate": pins}},
    }), encoding="utf-8")
    return gate


@pytest.fixture
def sqlite_uri(tmp_path: Path, monkeypatch) -> Path:
    monkeypatch.chdir(tmp_path)  # 아티팩트가 cwd의 ./mlruns에 가므로 tmp로 옮긴다
    db = tmp_path / "mlflow.db"
    monkeypatch.setenv("MLFLOW_TRACKING_URI", f"sqlite:///{db.as_posix()}")
    return db


def test_g2_gate_registers_with_tags_and_evidence(tmp_path: Path, sqlite_uri: Path, capsys):
    """G2-gate 통과 결과 → Staging 등록, 사유에 정답 수와 분모, --tag 태그, evidence/ 아래 근거 파일."""
    import mlflow
    from mlflow import MlflowClient

    run = _run_dir(tmp_path)
    gate = _g2_gate(tmp_path, run)
    manifest = tmp_path / "manifest.json"
    manifest.write_text("{}", encoding="utf-8")
    argv = ["--run-dir", str(run), "--gate-json", str(gate), "--name", "test-vision",
            "--tag", "candidate_model_sha256=abc", "--tag", "rules=g2-rules v5",
            "--evidence", str(gate), "--evidence", str(manifest)]
    assert register.main(argv) == 0, capsys.readouterr().err

    mv = MlflowClient().get_latest_versions("test-vision", stages=["Staging"])[0]
    assert mv.tags["gate_passed"] == "true"
    assert "후보 2440 / Production 2417 / v3 2303 (분모 2663)" in mv.tags["gate_reason"]
    assert mv.tags["candidate_model_sha256"] == "abc" and mv.tags["rules"] == "g2-rules v5"
    names = sorted(a.path for a in MlflowClient().list_artifacts(mv.run_id, "evidence"))
    assert names == ["evidence/gate.json", "evidence/manifest.json"]
    # 근거 파일은 모델 폴더에 섞이지 않는다. 추론 서버가 받는 것은 세 파일뿐이다.
    local = Path(mlflow.artifacts.download_artifacts("models:/test-vision/1", dst_path=str(tmp_path / "dl")))
    assert sorted(p.name for p in local.iterdir()) == ["classes.json", "model.onnx", "preprocess.json"]


def test_g2_gate_failure_is_refused(tmp_path: Path, sqlite_uri: Path, capsys):
    run = _run_dir(tmp_path)
    assert register.main(["--run-dir", str(run), "--gate-json", str(_g2_gate(tmp_path, run, passed=False))]) == 1
    assert "거부" in capsys.readouterr().err
    assert not sqlite_uri.exists()


def test_g2_gate_pin_mismatch_is_input_error(tmp_path: Path, sqlite_uri: Path, capsys):
    """게이트를 통과한 후보와 다른 model.onnx를 올리려 하면 MLflow에 손대기 전에 멈춘다."""
    run = _run_dir(tmp_path)
    pins = {f: _sha(run / f) for f in register.MODEL_FILES} | {"model.onnx": "0" * 64}
    assert register.main(["--run-dir", str(run), "--gate-json", str(_g2_gate(tmp_path, run, pins=pins))]) == 2
    assert "핀" in capsys.readouterr().err
    assert not sqlite_uri.exists()


def test_g2_gate_with_pins_requires_run_dir(tmp_path: Path, sqlite_uri: Path, capsys):
    run = _run_dir(tmp_path)
    assert register.main(["--run-id", "x", "--gate-json", str(_g2_gate(tmp_path, run))]) == 2
    assert "--run-dir" in capsys.readouterr().err
    assert not sqlite_uri.exists()


@pytest.mark.parametrize(
    "extra",
    [
        ["--tag", "noequals"],
        ["--tag", "=v"],
        ["--tag", "k="],
        ["--tag", "gate_passed=true"],
        ["--tag", "a=1", "--tag", "a=2"],
        ["--tag", "a:b=1"],
        ["--tag", "k=" + "x" * 5001],
        ["--evidence", "missing.json"],
    ],
)
def test_bad_tags_and_evidence_are_input_errors(tmp_path: Path, sqlite_uri: Path, capsys, extra):
    run = _run_dir(tmp_path)
    assert register.main(["--run-dir", str(run), *extra]) == 2
    assert "입력 오류" in capsys.readouterr().err
    assert not sqlite_uri.exists()


@pytest.mark.parametrize("broken", ["pass_not_bool", "no_rates", "no_pins", "partial_pins"])
def test_malformed_g2_gate_is_input_error(tmp_path: Path, sqlite_uri: Path, capsys, broken):
    """pass가 bool이 아님, rates 없음, 후보 핀 없음, 핀 일부 없음은 각각 입력 오류(2)다."""
    run = _run_dir(tmp_path)
    gate = _g2_gate(tmp_path, run)
    d = json.loads(gate.read_text(encoding="utf-8"))
    if broken == "pass_not_bool":
        d["regression"]["pass"] = "true"
    elif broken == "no_rates":
        del d["gate"]["rates"]
    elif broken == "no_pins":
        del d["inputs"]["model_pins"]
    else:
        del d["inputs"]["model_pins"]["candidate"]["preprocess.json"]
    gate.write_text(json.dumps(d), encoding="utf-8")
    assert register.main(["--run-dir", str(run), "--gate-json", str(gate)]) == 2
    assert "입력 오류" in capsys.readouterr().err
    assert not sqlite_uri.exists()

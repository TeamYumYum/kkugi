"""gate.py: ADR-11 게이트 판정과 종료 코드."""

from __future__ import annotations

import json
from pathlib import Path

import gate


def _write(path: Path, top1: float | None, version: str | None = "v1") -> Path:
    d = {"dataset_version": version}
    if top1 is not None:
        d["test_top1"] = top1
    path.write_text(json.dumps(d), encoding="utf-8")
    return path


def test_gate_outcomes(tmp_path: Path, capsys, monkeypatch):
    monkeypatch.delenv("MLFLOW_TRACKING_URI", raising=False)
    new = _write(tmp_path / "new.json", 0.80)
    assert gate.main(["--new", str(new), "--production", str(_write(tmp_path / "p1.json", 0.81))]) == 1
    assert gate.main(["--new", str(new), "--production", str(_write(tmp_path / "p2.json", 0.79)), "--out", str(tmp_path / "g.json")]) == 0
    assert gate.main(["--new", str(new)]) == 0  # Production 없음(첫 등록) → 통과
    out = json.loads((tmp_path / "g.json").read_text(encoding="utf-8"))
    assert out["passed"] is True and out["new"]["top1"] == 0.80 and out["production"]["top1"] == 0.79
    assert "통과" in capsys.readouterr().out


def test_gate_equal_passes(tmp_path: Path):
    new = _write(tmp_path / "n.json", 0.8430)
    assert gate.main(["--new", str(new), "--production", str(_write(tmp_path / "p.json", 0.8430))]) == 0


def test_gate_rejects_different_dataset_version(tmp_path: Path, capsys):
    new = _write(tmp_path / "n.json", 0.90, "aihub74-val-v2")
    prod = _write(tmp_path / "p.json", 0.80, "aihub74-val-v1")
    assert gate.main(["--new", str(new), "--production", str(prod)]) == 1
    out = capsys.readouterr().out
    assert "aihub74-val-v2" in out and "aihub74-val-v1" in out


def test_gate_mlflow_failure_is_an_error_not_a_pass(tmp_path: Path, monkeypatch, capsys):
    """서버 장애를 '첫 등록'으로 오인하면 비교 없이 통과한다. 조회 실패는 종료 코드 2여야 한다."""
    new = _write(tmp_path / "n.json", 0.80)
    monkeypatch.setenv("MLFLOW_TRACKING_URI", "http://127.0.0.1:9")
    monkeypatch.setattr(gate, "load_production_from_mlflow", lambda uri: (_ for _ in ()).throw(ValueError("연결 거부")))
    assert gate.main(["--new", str(new)]) == 2
    assert "연결 거부" in capsys.readouterr().err
    monkeypatch.setattr(gate, "load_production_from_mlflow", lambda uri: None)  # 등록 모델 없음 → 첫 등록
    assert gate.main(["--new", str(new)]) == 0


def test_gate_real_mlflow_client_maps_errors(tmp_path: Path, monkeypatch):
    """닫힌 포트에 실제 클라이언트로 붙으면 ValueError(종료 코드 2 경로)다. 재시도 0회·타임아웃 5초라 빨리 끝난다."""
    import pytest

    monkeypatch.delenv("MLFLOW_HTTP_REQUEST_MAX_RETRIES", raising=False)
    monkeypatch.delenv("MLFLOW_HTTP_REQUEST_TIMEOUT", raising=False)
    with pytest.raises(ValueError):
        gate.load_production_from_mlflow("http://127.0.0.1:9")


def test_gate_input_error(tmp_path: Path):
    bad = _write(tmp_path / "bad.json", None)
    assert gate.main(["--new", str(bad)]) == 2
    assert gate.main(["--new", str(tmp_path / "missing.json")]) == 2

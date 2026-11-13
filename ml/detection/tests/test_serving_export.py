"""서빙용 탐지 모델 내보내기. 모델·torch 없이 가짜 빌더로 돈다."""

from __future__ import annotations

import copy
import hashlib
import json

import pytest

from detection.serving import export as serving_export


@pytest.fixture
def serving_lock() -> dict:
    return copy.deepcopy(serving_export.load_lock())


@pytest.fixture
def serving_snapshot(tmp_path, serving_lock):
    root = tmp_path / "snapshot"
    root.mkdir()
    for name in serving_lock["model"]["files"]:
        data = f"synthetic {name}".encode()
        (root / name).write_bytes(data)
        serving_lock["model"]["files"][name] = hashlib.sha256(data).hexdigest()
    return root


def fake_build(snapshot, out, lock):
    out.write_bytes(b"onnx bytes")


def test_detector_json_fields(tmp_path, serving_lock, serving_snapshot):
    out = tmp_path / "detector"
    doc = serving_export.export(serving_snapshot, out, serving_lock, build=fake_build)

    written = json.loads((out / "detector.json").read_text(encoding="utf-8"))
    assert written == doc and (out / "model.onnx").read_bytes() == b"onnx bytes"
    assert {"input_size", "resize", "interpolation", "mean", "std", "threshold", "nms_iou", "min_side_ratio", "max_area",
            "postprocess", "max_boxes", "crop_margin", "source"} == set(written)
    assert (written["threshold"], written["postprocess"], written["max_boxes"]) == (0.1, "P3", 5)
    source = written["source"]
    assert source["model_id"] == "google/owlvit-base-patch32" and source["license"] == "apache-2.0"
    assert source["precision"] == "fp32" and len(source["queries"]) == 8
    assert source["model_sha256"] == hashlib.sha256(b"onnx bytes").hexdigest()


def test_overrides_change_only_cap_and_margin(tmp_path, serving_lock, serving_snapshot):
    doc = serving_export.export(serving_snapshot, tmp_path / "d", serving_lock, {"max_boxes": 6, "crop_margin": 0.1}, build=fake_build)
    assert (doc["max_boxes"], doc["crop_margin"], doc["threshold"]) == (6, 0.1, 0.1)


def test_export_rejects_unpinned_snapshot(tmp_path, serving_lock, serving_snapshot, capsys):
    (serving_snapshot / "model.safetensors").write_bytes(b"other weights")
    out = tmp_path / "detector"
    with pytest.raises(SystemExit) as exit_info:
        serving_export.export(serving_snapshot, out, serving_lock, build=fake_build)
    assert exit_info.value.code == 4 and not out.exists()
    assert "model.safetensors" in capsys.readouterr().err


def test_export_refuses_existing_output(tmp_path, serving_lock, serving_snapshot):
    out = tmp_path / "detector"
    out.mkdir()
    with pytest.raises(SystemExit) as exit_info:
        serving_export.export(serving_snapshot, out, serving_lock, build=fake_build)
    assert exit_info.value.code == 2 and list(out.iterdir()) == []


def test_lock_matches_serving_reader():
    """lock의 detector 값은 ai의 DetectorConfig가 읽을 수 있어야 한다. 키가 어긋나면 서빙에서 탐지가 꺼진다."""
    lock = serving_export.load_lock()
    doc = serving_export.detector_json(lock, "0" * 64)
    required = {"input_size", "resize", "interpolation", "mean", "std", "threshold", "nms_iou", "min_side_ratio", "max_area",
                "postprocess", "max_boxes"}
    assert required <= set(doc) and doc["resize"] in ("stretch", "pad") and doc["postprocess"] in ("P0", "P3")


def test_cap_above_contract_limit_is_rejected(tmp_path, serving_lock, serving_snapshot):
    out = tmp_path / "detector"
    with pytest.raises(SystemExit) as exit_info:
        serving_export.export(serving_snapshot, out, serving_lock, {"max_boxes": 7}, build=fake_build)
    assert exit_info.value.code == 2 and not out.exists()

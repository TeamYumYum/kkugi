from __future__ import annotations

import json

import pytest

from detection import owlv2_detect
from guard.exit_codes import INPUT_REJECTED, GuardError, run_cli

np = pytest.importorskip("numpy")


def _run_dir(tmp_path, label, raws: dict[str, dict]):
    """출력 JSON 하나와 사진별 raw npz 폴더를 만든다."""
    out = tmp_path / f"{label}.json"
    out.write_bytes(owlv2_detect.canonical_bytes({name: {"size": [1, 1], "dets": []} for name in raws}))
    raw = tmp_path / f"raw-{label}"
    raw.mkdir()
    for name, arrays in raws.items():
        with open(raw / f"{name}.npz", "wb") as f:
            np.savez(f, **arrays)
    return out, raw


def _arrays(logits=None, boxes=None):
    return {"logits": np.array([[0.5, 1.0]], dtype=np.float32) if logits is None else logits,
            "pred_boxes": np.array([[0.1, 0.2, 0.3, 0.4]], dtype=np.float32) if boxes is None else boxes}


def test_compare_identical(tmp_path):
    """V3 보조(리뷰 U1): 출력과 모든 raw 텐서가 비트 동일하면 결정적이고 최대 차이는 0이다."""
    a, ra = _run_dir(tmp_path, "a", {"x.jpg": _arrays(), "y.jpg": _arrays()})
    b, rb = _run_dir(tmp_path, "b", {"x.jpg": _arrays(), "y.jpg": _arrays()})
    report = owlv2_detect.compare(a, b, ra, rb)
    assert report["deterministic"] is True and report["photos"] == 2
    assert report["tensors"]["logits"]["files"] == 2 and report["tensors"]["logits"]["max_abs_diff"] == 0.0


@pytest.mark.parametrize("case", ["nan", "shape", "signed_zero", "dtype", "value"])
def test_compare_detects_tensor_difference(tmp_path, case):
    """V3 보조(리뷰 U1): NaN, 모양, 부호 있는 0, dtype, 값 차이는 모두 결정성 실패다."""
    other = {
        "nan": _arrays(logits=np.array([[np.nan, 1.0]], dtype=np.float32)),
        "shape": _arrays(logits=np.array([[0.5, 1.0]] * 3, dtype=np.float32)),
        "signed_zero": _arrays(boxes=np.array([[-0.0, 0.2, 0.3, 0.4]], dtype=np.float32)),
        "dtype": _arrays(logits=np.array([[0.5, 1.0]], dtype=np.float64)),
        "value": _arrays(logits=np.array([[0.5, 1.5]], dtype=np.float32)),
    }[case]
    base = _arrays(boxes=np.array([[0.0, 0.2, 0.3, 0.4]], dtype=np.float32)) if case == "signed_zero" else _arrays()
    a, ra = _run_dir(tmp_path, "a", {"x.jpg": base})
    b, rb = _run_dir(tmp_path, "b", {"x.jpg": other})
    report = owlv2_detect.compare(a, b, ra, rb)
    assert report["output_identical"] is True and report["deterministic"] is False
    key = "pred_boxes" if case == "signed_zero" else "logits"
    assert report["tensors"][key]["bit_identical"] is False and report["tensors"][key]["mismatched"] == ["x.jpg"]
    if case == "nan":
        assert report["tensors"]["logits"]["nan_b"] == 1 and report["tensors"]["logits"]["diff_has_nan"] is True
    if case == "value":
        assert report["tensors"]["logits"]["max_abs_diff"] == 0.5
    json.loads(owlv2_detect.canonical_bytes(report))  # NaN 없이 직렬화된다


@pytest.mark.parametrize("case", ["no_raw", "one_raw", "empty", "missing_file", "photo_lists_differ"])
def test_compare_requires_raw(tmp_path, case):
    """V3 보조(리뷰 U1): raw가 없거나, 비었거나, 사진 목록과 맞지 않으면 코드 2로 거부한다."""
    if case == "empty":
        a, ra = _run_dir(tmp_path, "a", {})
        b, rb = _run_dir(tmp_path, "b", {})
    else:
        a, ra = _run_dir(tmp_path, "a", {"x.jpg": _arrays(), "y.jpg": _arrays()})
        b, rb = _run_dir(tmp_path, "b", {"x.jpg": _arrays()} if case == "photo_lists_differ"
                         else {"x.jpg": _arrays(), "y.jpg": _arrays()})
    if case == "missing_file":
        (rb / "y.jpg.npz").unlink()
    raws = {"no_raw": (None, None), "one_raw": (ra, None)}.get(case, (ra, rb))
    with pytest.raises(GuardError) as e:
        owlv2_detect.compare(a, b, *raws)
    assert e.value.code == INPUT_REJECTED


def test_compare_cli_requires_raw(tmp_path):
    """V3 보조: 명령에서 raw 인자를 빼면 인자 오류로 끝나고 보고서를 만들지 않는다."""
    a, _ = _run_dir(tmp_path, "a", {"x.jpg": _arrays()})
    with pytest.raises(SystemExit) as e:
        owlv2_detect.main(["compare", "--a", str(a), "--b", str(a), "--report", str(tmp_path / "r.json")])
    assert e.value.code == 2
    assert not (tmp_path / "r.json").exists()
    assert run_cli(lambda: owlv2_detect.main(["compare", "--a", str(a), "--b", str(a), "--a-raw", str(tmp_path),
                                              "--b-raw", str(tmp_path), "--report", str(tmp_path / "r.json")])) == 2
    assert not (tmp_path / "r.json").exists()

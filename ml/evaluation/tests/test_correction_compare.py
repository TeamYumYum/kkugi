"""correction_compare: 승인 쌍 평가셋에서 두 모델 결과를 한 파일에 남긴다(S15P31E101-760 T6). 평가기는 가짜를 넣는다."""

from __future__ import annotations

import functools
import json
import logging
from pathlib import Path

import correction_compare as cmp


def _eval_set(tmp: Path) -> Path:
    d = tmp / "correction-eval"
    d.mkdir()
    rows = "".join(f"{i}_r1,A00{i},test,correction/work1024/{i}.jpg\n" for i in range(1, 5))
    (d / "labels.csv").write_text("stem,code,split,work_path\n" + rows, encoding="utf-8")
    (d / "stats.json").write_text(json.dumps({"dataset_version": "correction-v1", "input_sha256": "c" * 64, "rows": 4}),
                                  encoding="utf-8")
    return d


def test_compare_records_both_models(tmp_path: Path):
    eval_dir = _eval_set(tmp_path)
    new, current = tmp_path / "new", tmp_path / "current"
    new.mkdir()
    (new / "model.onnx").write_bytes(b"onnx")
    results = {new: {"top1": 0.75, "top5": 1.0, "n": 4}, current: {"top1": 0.5, "top5": 0.75, "n": 4}}
    calls = []

    def fake(model_dir: Path, ev: Path, use_box: bool, batch_size: int) -> dict:
        calls.append((model_dir, ev, use_box))
        return {"split": "test", "classes": 1, **results[model_dir]}

    doc = cmp.compare(new_model=new, current_model=current, eval_dir=eval_dir, evaluate=fake)
    assert calls == [(new, eval_dir, True), (current, eval_dir, True)]  # 두 모델을 같은 평가셋·같은 입력 조건으로 잰다
    import hashlib

    assert doc["models"]["new"] == {"model_dir": new.as_posix(), "model_onnx_sha256": hashlib.sha256(b"onnx").hexdigest(),
                                    "top1": 0.75, "top5": 1.0, "n": 4, "dropped_rows": 0, "full_coverage": True}
    assert doc["models"]["current"]["model_onnx_sha256"] is None
    assert {k: doc["models"]["current"][k] for k in ("top1", "top5", "n")} == {"top1": 0.5, "top5": 0.75, "n": 4}
    assert doc["eval_set"]["dataset_version"] == "correction-v1" and doc["eval_set"]["input_sha256"] == "c" * 64
    assert doc["eval_set"]["split"] == "test" and doc["same_n"] is True and doc["input"] == "label-box crop"
    assert doc["eval_set"]["rows"] == 4 and doc["all_rows_evaluated"] is True


def test_compare_flags_different_counts(tmp_path: Path):
    eval_dir = _eval_set(tmp_path)
    counts = {"new": 4, "current": 3}
    doc = cmp.compare(new_model=Path("new"), current_model=Path("current"), eval_dir=eval_dir, use_box=False,
                      evaluate=lambda m, e, b, s: {"top1": 1.0, "top5": 1.0, "n": counts[m.name]})
    assert doc["same_n"] is False and doc["input"] == "full image"
    assert doc["models"]["current"]["dropped_rows"] == 1 and doc["all_rows_evaluated"] is False


def test_compare_flags_rows_dropped_by_both_models(tmp_path: Path, monkeypatch, caplog):
    """두 모델이 같은 수의 행을 잃으면 `same_n`은 true다. 평가셋 행 수와 대조해 빠진 행을 따로 드러낸다(리뷰 F1)."""
    eval_dir = _eval_set(tmp_path)

    def fake(m: Path, e: Path, b: bool, s: int) -> dict:
        return {"top1": 1.0, "top5": 1.0, "n": 3}

    doc = cmp.compare(new_model=Path("new"), current_model=Path("current"), eval_dir=eval_dir, evaluate=fake)
    assert doc["same_n"] is True and doc["all_rows_evaluated"] is False
    for role in ("new", "current"):
        assert (doc["models"][role]["dropped_rows"], doc["models"][role]["full_coverage"]) == (1, False)

    # CLI는 결과 JSON에 같은 값을 쓰고, 빠진 행이 있으면 모델마다 경고한다
    monkeypatch.delenv("MLFLOW_TRACKING_URI", raising=False)
    monkeypatch.setattr(cmp, "compare", functools.partial(cmp.compare, evaluate=fake))
    out = tmp_path / "result.json"
    with caplog.at_level(logging.WARNING, logger="correction_compare"):
        assert cmp.main(["--new", "new", "--current", "current", "--eval-set", str(eval_dir), "--out", str(out)]) == 0
    assert json.loads(out.read_text(encoding="utf-8"))["all_rows_evaluated"] is False
    warned = [r.getMessage() for r in caplog.records if r.levelno == logging.WARNING]
    assert len(warned) == 2 and all("4행 중 1행" in w for w in warned)

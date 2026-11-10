"""train_classifier의 W09-b 헤드 확장(S15P31E101-436 플랜 2.7, T15~T17). 합성 데이터와 작은 모델로 CPU에서 돈다."""

from __future__ import annotations

import json
from pathlib import Path

import pytest

pytest.importorskip("torch")  # torch 없는 환경(CI verify-ml)에서는 이 파일 전체를 건너뛴다
import train_classifier as tc
from test_train_classifier import _small_cfg
from test_train_classifier_w09a import _v2_dataset


def _base(tmp: Path) -> tuple[Path, Path]:
    """3클래스로 한 번 학습한 시작 가중치와 그 classes.json."""
    ds = _v2_dataset(tmp / "base", n_classes=3)
    tc.train(_small_cfg(ds, "base"), tmp / "runs")
    return tmp / "runs" / "base" / "best.pt", tmp / "runs" / "base" / "classes.json"


def _extend_cfg(ds: Path, name: str, ckpt: Path, classes: Path, **kw) -> dict:
    return _small_cfg(ds, name, dataset_labels_sha256=tc.sha256_file(ds / "labels.csv"), torch_threads=2,
                      init_checkpoint=str(ckpt), init_checkpoint_sha256=tc.sha256_file(ckpt), init_classes_json=str(classes),
                      init_extend_classes=True, **kw)


def test_head_extension_copies_old_rows(tmp_path: Path):
    """T15: 3클래스 체크포인트에 2클래스를 더하면 기존 출력 행의 가중치·편향과 다른 텐서가 바이트 단위로 같다."""
    import torch

    ckpt, classes = _base(tmp_path)
    ds = _v2_dataset(tmp_path / "ext", n_classes=5)
    codes = sorted(json.loads((ds / "classes.json").read_text(encoding="utf-8")))
    assert codes[:3] == tc.class_codes(classes)
    model = tc.make_model(_extend_cfg(ds, "ext", ckpt, classes), codes)
    state, loaded = torch.load(ckpt, map_location="cpu", weights_only=True), model.state_dict()
    assert loaded["fc.weight"].shape[0] == 5 and loaded["fc.bias"].shape[0] == 5
    assert torch.equal(loaded["fc.weight"][:3], state["fc.weight"]) and torch.equal(loaded["fc.bias"][:3], state["fc.bias"])
    assert all(torch.equal(loaded[k], v) for k, v in state.items() if not k.startswith("fc."))


def test_extension_rejects_bad_start(tmp_path: Path):
    """T16: SHA가 다르거나 기존 클래스 순서가 다르거나 신규 클래스가 없으면 학습 시작 전에 거부한다."""
    ckpt, classes = _base(tmp_path)
    ds = _v2_dataset(tmp_path / "ext", n_classes=5)
    codes = sorted(json.loads((ds / "classes.json").read_text(encoding="utf-8")))
    good = _extend_cfg(ds, "ext", ckpt, classes)
    with pytest.raises(tc.ConfigError, match="SHA"):
        tc.make_model(dict(good, init_checkpoint_sha256="0" * 64), codes)
    reordered = tmp_path / "reordered.json"
    doc = json.loads(classes.read_text(encoding="utf-8"))
    reordered.write_text(json.dumps([dict(c, index=len(doc) - 1 - c["index"]) for c in doc]), encoding="utf-8")
    with pytest.raises(tc.ConfigError, match="앞부분"):
        tc.make_model(dict(good, init_classes_json=str(reordered)), codes)
    with pytest.raises(tc.ConfigError, match="앞부분"):
        tc.make_model(good, codes[:3])  # 신규 클래스가 없다
    with pytest.raises(tc.ConfigError, match="순서"):
        tc.make_model(dict(good, init_extend_classes=False), codes)  # 확장을 켜지 않으면 지금처럼 같은 순서만 받는다
    with pytest.raises(tc.ConfigError, match="init_checkpoint"):
        tc.validate_w09a(dict(good, init_checkpoint=None, init_checkpoint_sha256=None, init_classes_json=None))
    with pytest.raises(tc.ConfigError, match="true"):
        tc.validate_w09a(dict(good, init_extend_classes="yes"))
    import torch

    state = torch.load(ckpt, map_location="cpu", weights_only=True)  # 리뷰 F6: 헤드가 아닌 텐서 모양이 다르면 거부
    model = tc.make_model(dict(good, init_checkpoint=None, init_extend_classes=False), codes)
    bad = dict(state, **{"conv1.weight": torch.zeros(1, 3, 7, 7)})
    with pytest.raises(tc.ConfigError, match="헤드가 아닌"):
        tc.extend_head(model, bad, 3, 5)


def test_extension_smoke_train(tmp_path: Path):
    """T17: 확장 학습이 끝나고 classes.json·model.onnx·result.json이 3+2 출력으로 생긴다."""
    ckpt, classes = _base(tmp_path)
    ds = _v2_dataset(tmp_path / "ext", n_classes=5)
    result = tc.train(_extend_cfg(ds, "ext", ckpt, classes, max_train_batches=2), tmp_path / "runs")
    out = tmp_path / "runs" / "ext"
    assert result["classes"] == 5 and result["init_new_codes"] == ["01011003", "01011004"]
    assert [c["code"] for c in json.loads((out / "classes.json").read_text(encoding="utf-8"))][:3] == tc.class_codes(classes)
    assert (out / "model.onnx").is_file() and json.loads((out / "result.json").read_text(encoding="utf-8"))["classes"] == 5
    hist = json.loads((out / "history.json").read_text(encoding="utf-8"))  # 리뷰 F1: 선택은 기존 클래스 val로 한다
    assert hist[-1]["val_existing_n"] == 3 * 4 and hist[-1]["val_n"] == 5 * 4

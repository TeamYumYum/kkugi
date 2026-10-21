"""train_classifier 단위·소형 통합 테스트. GPU·사전학습 가중치 없이 합성 데이터셋과 작은 모델로 CPU에서 돈다."""

from __future__ import annotations

import csv
import json
from pathlib import Path

import pytest
import yaml

import train_classifier as tc


def test_pick_subset_is_deterministic_and_sorted():
    codes = [f"{i:08d}" for i in range(100)]
    a = tc.pick_subset(codes, 10, seed=0)
    assert a == tc.pick_subset(list(reversed(codes)), 10, seed=0) and a == sorted(a) and len(a) == 10
    assert a != tc.pick_subset(codes, 10, seed=1)
    assert tc.pick_subset(codes, None, 0) == codes and tc.pick_subset(codes, 500, 0) == codes


def test_crop_box_adds_margin_and_clamps():
    assert tc.crop_box((100, 100, 300, 200), (1024, 768), 0.10) == (80, 90, 320, 210)
    assert tc.crop_box((0, 0, 1024, 768), (1024, 768), 0.10) == (0, 0, 1024, 768)
    assert tc.crop_box(None, (640, 480), 0.10) == (0, 0, 640, 480)
    # 퇴화한 상자(높이 0, 뒤집힌 좌표)는 전체 사진으로 대신한다. 실데이터에서 ZeroDivisionError를 냈던 경우다
    assert tc.crop_box((100, 200, 300, 200), (640, 480), 0.10) == (0, 0, 640, 480)
    assert tc.crop_box((300, 300, 100, 100), (640, 480), 0.10) == (0, 0, 640, 480)


def test_cosine_with_warmup_shape():
    assert tc.cosine_with_warmup(0, 100, 10) == pytest.approx(0.1)
    assert tc.cosine_with_warmup(9, 100, 10) == pytest.approx(1.0)
    assert tc.cosine_with_warmup(100, 100, 10) == pytest.approx(0.0, abs=1e-9)
    assert 0.4 < tc.cosine_with_warmup(55, 100, 10) < 0.6


def test_load_config_overrides_and_rejects_unknown(tmp_path: Path):
    cfg_path = tmp_path / "a.yaml"
    cfg_path.write_text("dataset_dir: d\nepochs: 3\n", encoding="utf-8")
    cfg = tc.load_config(cfg_path, ["epochs=1", "subset_classes=5", "lr=1e-4", "pretrained=false"])
    assert cfg["epochs"] == 1 and cfg["subset_classes"] == 5 and cfg["name"] == "a" and cfg["img_size"] == 384
    assert cfg["lr"] == pytest.approx(1e-4) and isinstance(cfg["lr"], float)  # YAML 1.1은 1e-4를 문자열로 읽는다
    assert cfg["pretrained"] is False
    with pytest.raises(tc.ConfigError):
        tc.load_config(cfg_path, ["nope=1"])
    with pytest.raises(tc.ConfigError):
        tc.load_config(cfg_path, ["lr=abc"])
    (tmp_path / "b.yaml").write_text("epochs: 1\n", encoding="utf-8")
    with pytest.raises(tc.ConfigError):
        tc.load_config(tmp_path / "b.yaml", [])
    (tmp_path / "c.yaml").write_text("dataset_dir: d\nepoch: 5\n", encoding="utf-8")  # 오타 키는 yaml에서도 거부
    with pytest.raises(tc.ConfigError, match="epoch"):
        tc.load_config(tmp_path / "c.yaml", [])


def _make_dataset(tmp: Path, n_classes: int = 3, per_split: int = 4) -> Path:
    from PIL import Image

    d = tmp / "ds"
    (d / "work1024").mkdir(parents=True)
    classes = {f"0101100{i}": {"name": f"음식{i}", "serving_g": 100, "nutrition": {"kcal": 100.0}} for i in range(n_classes)}
    (d / "classes.json").write_text(json.dumps(classes, ensure_ascii=False), encoding="utf-8")
    (d / "stats.json").write_text(json.dumps({"dataset_version": "test-v0"}), encoding="utf-8")
    fields = ["stem", "set_id", "code", "split", "raw_path", "work_path", "raw_w", "raw_h", "work_w", "work_h",
              "dish_xmin", "dish_ymin", "dish_xmax", "dish_ymax", "food_xmin", "food_ymin", "food_xmax", "food_ymax", "multi_food"]
    with open(d / "labels.csv", "w", encoding="utf-8", newline="") as f:
        w = csv.DictWriter(f, fieldnames=fields)
        w.writeheader()
        for ci, code in enumerate(classes):
            for split in ("train", "val", "test"):
                for k in range(per_split):
                    stem = f"01_011_{code}_{ci}{k}_{split}"
                    (d / "work1024" / code).mkdir(exist_ok=True)
                    Image.new("RGB", (120, 90), (ci * 60, 100, 200 - ci * 60)).save(d / "work1024" / code / f"{stem}.jpg")
                    w.writerow({"stem": stem, "set_id": stem, "code": code, "split": split, "raw_path": "", "work_path": f"work1024/{code}/{stem}.jpg",
                                "raw_w": 480, "raw_h": 360, "work_w": 120, "work_h": 90, "dish_xmin": 5, "dish_ymin": 5, "dish_xmax": 115, "dish_ymax": 85,
                                "food_xmin": 20, "food_ymin": 15, "food_xmax": 100, "food_ymax": 75, "multi_food": 0})
    return d


def test_train_end_to_end_cpu_small(tmp_path: Path):
    """작은 모델·합성 데이터로 학습 → best.pt → ONNX 내보내기와 onnxruntime 검증까지 한 바퀴 돈다."""
    ds = _make_dataset(tmp_path)
    cfg_path = tmp_path / "tiny.yaml"
    cfg_path.write_text(yaml.safe_dump({"dataset_dir": str(ds), "model": "resnet18", "pretrained": False, "img_size": 64,
                                        "epochs": 2, "batch_size": 4, "num_workers": 0, "amp": False, "head_warmup_epochs": 1,
                                        "warmup_epochs": 1, "lr": 1e-3}), encoding="utf-8")
    cfg = tc.load_config(cfg_path, [])
    result = tc.train(cfg, tmp_path / "runs")
    out = tmp_path / "runs" / "tiny"
    assert result["classes"] == 3 and result["test_n"] == 12 and 0.0 <= result["test_top1"] <= 1.0
    assert result["onnx_max_abs_diff"] < 1e-3
    for name in ("best.pt", "model.onnx", "classes.json", "preprocess.json", "result.json", "history.json", "config.yaml", "train.log"):
        assert (out / name).exists(), name
    classes = json.loads((out / "classes.json").read_text(encoding="utf-8"))
    assert [c["index"] for c in classes] == [0, 1, 2] and classes[0]["name"] == "음식0" and classes[0]["nutrition"]["kcal"] == 100.0
    pre = json.loads((out / "preprocess.json").read_text(encoding="utf-8"))
    assert pre["input_size"] == 64 and pre["exif_transpose"] is False and pre["interpolation"] == "bicubic"
    assert pre["training_crop"] == {"box_source": ["food", "dish", "full"], "margin": 0.10} and "serving_note" in pre
    assert result["test_input"] == "label-box crop + margin"
    history = json.loads((out / "history.json").read_text(encoding="utf-8"))
    assert len(history) == 2 and all("val_top1" in h for h in history)


def test_train_fails_early_when_classes_json_misses_a_code(tmp_path: Path):
    ds = _make_dataset(tmp_path)
    classes = json.loads((ds / "classes.json").read_text(encoding="utf-8"))
    classes.pop("01011002")
    (ds / "classes.json").write_text(json.dumps(classes, ensure_ascii=False), encoding="utf-8")
    cfg_path = tmp_path / "x.yaml"
    cfg_path.write_text(yaml.safe_dump({"dataset_dir": str(ds), "model": "resnet18", "pretrained": False, "img_size": 64, "epochs": 1,
                                        "batch_size": 4, "num_workers": 0, "amp": False}), encoding="utf-8")
    with pytest.raises(tc.ConfigError, match="01011002"):
        tc.train(tc.load_config(cfg_path, []), tmp_path / "runs")


def test_subset_training_uses_only_selected_classes(tmp_path: Path):
    ds = _make_dataset(tmp_path, n_classes=4)
    cfg_path = tmp_path / "sub.yaml"
    cfg_path.write_text(yaml.safe_dump({"dataset_dir": str(ds), "model": "resnet18", "pretrained": False, "img_size": 64, "epochs": 1,
                                        "batch_size": 4, "num_workers": 0, "amp": False, "subset_classes": 2, "head_warmup_epochs": 0,
                                        "warmup_epochs": 0}), encoding="utf-8")
    result = tc.train(tc.load_config(cfg_path, []), tmp_path / "runs")
    assert result["classes"] == 2 and result["test_n"] == 8


@pytest.mark.parametrize("value", [False, "true"])
def test_train_rejects_wrong_orientation_policy(tmp_path, value):
    ds = _make_dataset(tmp_path)
    (ds / "stats.json").write_text(json.dumps({"dataset_version":"v3", "preprocessing":{"exif_transpose":True}}))
    cfg = dict(tc.DEFAULTS, name="bad-policy", dataset_dir=str(ds), exif_transpose=value)
    with pytest.raises(tc.ConfigError, match="exif_transpose"):
        tc.train(cfg, tmp_path / "runs")


def test_v3_config_exports_orientation(tmp_path):
    ds = _make_dataset(tmp_path, n_classes=2)
    (ds / "stats.json").write_text(json.dumps({"dataset_version":"v3", "preprocessing":{"exif_transpose":True}}))
    cfg = dict(tc.DEFAULTS, name="v3", dataset_dir=str(ds), exif_transpose=True, model="resnet18",
               pretrained=False, img_size=64, epochs=1, batch_size=4, num_workers=0,
               amp=False, head_warmup_epochs=0, warmup_epochs=0)
    tc.train(cfg, tmp_path / "runs")
    pre = json.loads((tmp_path / "runs/v3/preprocess.json").read_text())
    assert pre["exif_transpose"] is True

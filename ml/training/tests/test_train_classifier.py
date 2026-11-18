"""train_classifier 단위·소형 통합 테스트. GPU·사전학습 가중치 없이 합성 데이터셋과 작은 모델로 CPU에서 돈다."""

from __future__ import annotations

import csv
import json
from pathlib import Path

import pytest
import yaml

pytest.importorskip("torch")  # torch 없는 환경(CI verify-ml)에서는 이 파일 전체를 건너뛴다
import train_classifier as tc  # noqa: E402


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


# ----------------------------------------------------------------------------- 클래스 균형·DDP·정규화 (S15P31E101-235)


def _small_cfg(ds: Path, name: str, **kw) -> dict:
    return dict(tc.DEFAULTS, name=name, dataset_dir=str(ds), model="resnet18", pretrained=False, img_size=64, epochs=1,
                batch_size=4, num_workers=0, amp=False, head_warmup_epochs=0, warmup_epochs=0, **kw)


def test_balance_weights_follow_power():
    codes = ["A"] * 9 + ["B"]
    for power, ratio in ((0.0, 9.0), (0.5, 3.0), (1.0, 1.0)):
        w = tc.balance_weights(codes, power)
        assert sum(w[:9]) / w[9] == pytest.approx(ratio)


def test_balanced_sampler_is_deterministic_and_disjoint_across_ranks():
    weights = tc.balance_weights(["A"] * 30 + ["B"] * 10, 0.5)
    single = tc.BalancedDistributedSampler(weights, rank=0, world_size=1, seed=7)
    r0, r1 = (tc.BalancedDistributedSampler(weights, rank=r, world_size=2, seed=7) for r in (0, 1))
    for s in (single, r0, r1):
        s.set_epoch(3)
    a, b, full = list(r0), list(r1), list(single)
    assert len(a) == len(b) == len(r0) == 20
    assert sorted(a + b) == sorted(full)  # 두 rank가 같은 추출을 나눠 가진다(복원 추출이라 같은 표본이 두 번 나올 수는 있다)
    interleaved = [x for pair in zip(a, b) for x in pair]
    assert interleaved == full
    assert list(r0) == a  # 같은 epoch면 같은 순서
    r0.set_epoch(4)
    assert list(r0) != a


def test_load_config_rejects_balance_power_out_of_range(tmp_path: Path):
    cfg_path = tmp_path / "a.yaml"
    cfg_path.write_text("dataset_dir: d\nclass_balance_power: 1.5\n", encoding="utf-8")
    with pytest.raises(tc.ConfigError, match="class_balance_power"):
        tc.load_config(cfg_path, [])
    assert tc.load_config(cfg_path, ["class_balance_power=0.5"])["class_balance_power"] == pytest.approx(0.5)


def test_preprocess_records_model_normalization(tmp_path: Path, monkeypatch):
    import timm

    clip_mean, clip_std = (0.48145466, 0.4578275, 0.40821073), (0.26862954, 0.26130258, 0.27577711)
    real = timm.create_model

    def create_with_clip_cfg(*args, **kwargs):
        model = real(*args, **kwargs)
        model.pretrained_cfg = {**model.pretrained_cfg, "mean": clip_mean, "std": clip_std}
        return model

    monkeypatch.setattr(timm, "create_model", create_with_clip_cfg)
    tc.train(_small_cfg(_make_dataset(tmp_path, n_classes=2), "clip", class_balance_power=0.5), tmp_path / "runs")
    pre = json.loads((tmp_path / "runs/clip/preprocess.json").read_text())
    assert pre["mean"] == pytest.approx(clip_mean) and pre["std"] == pytest.approx(clip_std)


def test_imagenet_models_keep_imagenet_normalization(tmp_path: Path):
    tc.train(_small_cfg(_make_dataset(tmp_path, n_classes=2), "imnet"), tmp_path / "runs")
    pre = json.loads((tmp_path / "runs/imnet/preprocess.json").read_text())
    assert pre["mean"] == pytest.approx(tc.IMAGENET_MEAN) and pre["std"] == pytest.approx(tc.IMAGENET_STD)


def test_ddp_two_process_cpu_writes_artifacts_once(tmp_path: Path):
    """torchrun 2프로세스(gloo, CPU)로 실제 CLI를 돌린다. 산출물은 rank 0만 쓴다."""
    import os
    import subprocess
    import sys

    ds = _make_dataset(tmp_path)
    cfg_path = tmp_path / "ddp.yaml"
    cfg_path.write_text(yaml.safe_dump({"dataset_dir": str(ds), "model": "resnet18", "pretrained": False, "img_size": 64,
                                        "epochs": 2, "batch_size": 2, "num_workers": 0, "amp": False, "head_warmup_epochs": 1,
                                        "warmup_epochs": 1, "lr": 1e-3, "class_balance_power": 0.5}), encoding="utf-8")
    env = {**os.environ, "CUDA_VISIBLE_DEVICES": "", "OMP_NUM_THREADS": "1"}
    script = Path(tc.__file__)
    proc = subprocess.run([sys.executable, "-m", "torch.distributed.run", "--standalone", "--nnodes", "1", "--nproc_per_node", "2",
                           str(script), "--config", str(cfg_path), "--out", str(tmp_path / "runs")],
                          env=env, capture_output=True, text=True, timeout=600)
    assert proc.returncode == 0, proc.stdout[-3000:] + proc.stderr[-3000:]
    out = tmp_path / "runs" / "ddp"
    result = json.loads((out / "result.json").read_text(encoding="utf-8"))
    assert result["world_size"] == 2 and result["global_batch_size"] == 4 and result["classes"] == 3
    for name in ("best.pt", "model.onnx", "classes.json", "preprocess.json", "history.json"):
        assert (out / name).exists(), name
    assert len(json.loads((out / "history.json").read_text(encoding="utf-8"))) == 2
    assert (out / "train.log").read_text(encoding="utf-8").count("완료: val top1") == 1  # rank 0만 기록한다


class _FakeMlflow:
    """MLflow 서버 없이 run에 남는 태그를 모은다."""

    def __init__(self):
        self.tags: dict[str, str] = {}

    def set_tracking_uri(self, uri): pass
    def set_experiment(self, name): pass
    def log_params(self, params): pass
    def log_metrics(self, metrics, step=None): pass
    def log_artifact(self, path, artifact_path=None): pass

    def start_run(self, run_name=None):
        import contextlib

        return contextlib.nullcontext()

    def set_tags(self, tags):
        self.tags.update(tags)


def test_run_tags_include_correction_dataset(tmp_path: Path, monkeypatch):
    """승인 쌍을 합친 입력(stats.json의 correction 절)이면 그 버전·입력 SHA를, 모든 run에 labels.csv SHA를 태그로 남긴다(760 T7)."""
    import hashlib
    import sys

    ds = _make_dataset(tmp_path)
    stats = {"dataset_version": "v2+correction-v1", "correction": {"dataset_version": "correction-v1", "input_sha256": "c" * 64}}
    (ds / "stats.json").write_text(json.dumps(stats), encoding="utf-8")
    fake = _FakeMlflow()
    monkeypatch.setitem(sys.modules, "mlflow", fake)
    monkeypatch.setenv("MLFLOW_TRACKING_URI", "http://mlflow.invalid")
    cfg = {**tc.DEFAULTS, "name": "run", "dataset_dir": str(ds)}
    result = {"dataset_version": "v2+correction-v1", "test_top1": None, "test_top5": None, "onnx_max_abs_diff": 0.0}
    tc._log_to_mlflow(cfg, tmp_path, result, [])
    assert fake.tags["dataset_labels_sha256"] == hashlib.sha256((ds / "labels.csv").read_bytes()).hexdigest()
    assert fake.tags["correction_dataset_version"] == "correction-v1"
    assert fake.tags["correction_input_sha256"] == "c" * 64
    assert fake.tags["dataset_version"] == "v2+correction-v1"

    # correction 절이 없는 데이터셋은 labels.csv SHA만 더한다
    (ds / "stats.json").write_text(json.dumps({"dataset_version": "test-v0"}), encoding="utf-8")
    fake.tags.clear()
    tc._log_to_mlflow(cfg, tmp_path, {**result, "dataset_version": "test-v0"}, [])
    assert "dataset_labels_sha256" in fake.tags and "correction_dataset_version" not in fake.tags

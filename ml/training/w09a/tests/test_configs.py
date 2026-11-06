"""W09-a 팔 설정이 규칙과 승인된 매개변수(Q-434-3·8 A)를 따르는지 본다. 결과를 본 뒤 고치면 이 테스트가 먼저 깨진다."""

from __future__ import annotations

from pathlib import Path

import yaml

from guard import rules as rules_mod

CONFIGS = Path(__file__).resolve().parents[2] / "configs"
ARMS = {"w09a_a1_r11": (0.5, 0.0), "w09a_a1_r31": (0.25, 0.0), "w09a_a2_r11": (0.5, 0.5), "w09a_a2_r31": (0.25, 0.5)}
FIXED = {"model": "convnext_base.clip_laion2b_augreg_ft_in12k_in1k_384", "pretrained": False, "img_size": 384, "epochs": 3,
         "batch_size": 128, "lr": 1.0e-4, "warmup_epochs": 0, "head_warmup_epochs": 0, "label_smoothing": 0.1,
         "exif_transpose": True, "class_balance_power": 0.5, "seed": 42, "distill_temperature": 2.0,
         "save_epoch_checkpoints": True}
PATH_KEYS = ("dataset_dir", "image_root", "dataset_labels_sha256", "init_checkpoint", "init_checkpoint_sha256", "init_classes_json",
             "det_crop_source", "det_crop_source_sha256", "distill_teacher", "distill_teacher_sha256", "distill_classes_json")


def test_arm_configs_follow_rules_and_plan():
    rules = rules_mod.load(rules_mod.DEFAULT_RULES)
    ratios = {"1:1": 0.5, "3:1": 0.25}  # 정답:탐지(Q-434-3 A). 규칙의 두 비율과 같은 수다
    assert sorted(ratios) == sorted(rules["selection"]["mix_ratios"])
    for name, (prob, weight) in ARMS.items():
        cfg = yaml.safe_load((CONFIGS / f"{name}.yaml").read_text(encoding="utf-8"))
        assert cfg["name"] == name
        assert {k: cfg[k] for k in FIXED} == FIXED, name
        assert cfg["det_crop_prob"] == prob and prob in ratios.values()
        assert cfg["distill_weight"] == weight
        assert cfg["arm_stop_permille"] == rules["stops"]["S4"]["arm_stop_below_a0_permille"]
        assert ("distill_teacher_model" in cfg) == (weight > 0)
        assert not any(k in cfg for k in PATH_KEYS), f"{name}: 경로·SHA는 실행 때 --set으로 준다"


def test_w12_configs_only_lower_workers():
    """434 CPU 재발 방지(Q-CPU-3 A, H2): `_w12` 팔 설정은 원래 설정에서 이름, `num_workers`(48 -> 12), `torch_threads` 8만 다르다."""
    for name in ARMS:
        old = yaml.safe_load((CONFIGS / f"{name}.yaml").read_text(encoding="utf-8"))
        new = yaml.safe_load((CONFIGS / f"{name}_w12.yaml").read_text(encoding="utf-8"))
        assert old["num_workers"] == 48 and new["num_workers"] == 12 and new["name"] == f"{name}_w12"
        assert "torch_threads" not in old and new["torch_threads"] == 8 and 12 + 8 + 1 <= 48
        skip = ("name", "num_workers", "torch_threads")
        assert {k: v for k, v in new.items() if k not in skip} == {k: v for k, v in old.items() if k not in skip}


def test_lr1e5_configs_only_lower_lr():
    """434 S4 재실행(2026-11-06 "lr 1e-5로 재실행"): `_w12_lr1e5` 팔 설정은 `_w12` 설정에서 이름과 lr(1e-4 -> 1e-5)만 다르다.
    결과를 본 뒤의 매개변수 변경이며 팔 중단 규칙(10‰)은 그대로다."""
    for name in ARMS:
        base = yaml.safe_load((CONFIGS / f"{name}_w12.yaml").read_text(encoding="utf-8"))
        new = yaml.safe_load((CONFIGS / f"{name}_w12_lr1e5.yaml").read_text(encoding="utf-8"))
        assert base["lr"] == 1.0e-4 and new["lr"] == 1.0e-5 and new["name"] == f"{name}_w12_lr1e5"
        assert new["arm_stop_permille"] == 10
        skip = ("name", "lr")
        assert {k: v for k, v in new.items() if k not in skip} == {k: v for k, v in base.items() if k not in skip}

"""음식 분류기 fine-tune (S15P31E101-86).

`ml/datasets/aihub74_build.py`가 만든 데이터셋(`labels.csv`, `work1024/`, `classes.json`)을 읽어 timm 사전학습 모델을
fine-tune하고, 추론 서버가 바로 쓰는 아티팩트 세 개(`model.onnx`, `classes.json`, `preprocess.json`)를 남긴다.

설정은 yaml 하나다(`configs/*.yaml`). 같은 yaml이면 같은 실험이다. 실행 예:

    python ml/training/train_classifier.py --config ml/training/configs/convnext_t_384.yaml --out C:/aihub/runs

규칙의 근거는 `plans/vision-training-plan.md` D4·D2-1·S2와 `plans/S15P31E101-86.md`다.

- 크롭·리사이즈는 학습 시점에 한다. 음식 상자 + 여백(기본 10%). 상자가 없으면 dish 상자, 그것도 없으면 전체.
- v3 작업본은 빌드 시 EXIF 방향을 교정한다. exif_transpose 설정은 서빙 아티팩트에 전달한다.
- 정규화는 사전학습 모델의 평균·표준편차(timm `pretrained_cfg`)를 쓴다. CLIP 계열은 ImageNet 값과 다르다.
- MLflow는 `MLFLOW_TRACKING_URI`가 있을 때만 기록하고, 없거나 서버가 죽어 있어도 학습은 끝까지 간다.
- `torchrun --nproc_per_node N`으로 띄우면 GPU N장 분산 학습(DDP)이다(S15P31E101-235). `batch_size`는 GPU 1장 기준이고,
  평가·저장·ONNX·MLflow는 rank 0만 한다.
- W09-a 보완 학습(S15P31E101-434)의 키는 모두 기본값이 "끔"이다. 시작 가중치(`init_*`), 탐지 크롭 혼합(`det_crop_*`),
  v3 증류(`distill_*`), 시작 모델 대비 팔 중단(`arm_stop_permille`), epoch별 checkpoint(`save_epoch_checkpoints`)다.
"""

from __future__ import annotations

import argparse
import csv
import hashlib
import json
import logging
import math
import os
import random
import sys
import time
from collections import Counter, defaultdict
from dataclasses import dataclass
from datetime import timedelta
from pathlib import Path

import numpy as np
import torch
import torch.distributed as dist
import yaml
from PIL import Image
from torch import nn
from torch.utils.data import DataLoader, Dataset, DistributedSampler, Sampler
from torchvision import transforms as T

IMAGENET_MEAN = (0.485, 0.456, 0.406)
IMAGENET_STD = (0.229, 0.224, 0.225)

log = logging.getLogger("train_classifier")

DEFAULTS: dict = {
    "name": None,                  # run 이름. 없으면 yaml 파일 이름
    "dataset_dir": None,           # aihub74-val-v1 폴더(필수)
    "model": "convnext_tiny.fb_in22k_ft_in1k",
    "pretrained": True,            # 테스트는 False로 작은 모델을 쓴다
    "img_size": 384,
    "epochs": 12,
    "batch_size": 32,
    "lr": 3e-4,
    "weight_decay": 0.05,
    "label_smoothing": 0.1,
    "warmup_epochs": 1,            # lr 워밍업
    "head_warmup_epochs": 1,       # 백본 동결, 분류 헤드만 학습
    "exif_transpose": False,        # 서빙 원본의 EXIF 방향. v3 작업본은 이미 정방향이다
    "crop_margin": 0.10,
    "subset_classes": None,        # 정수면 그 수만큼 클래스를 결정적으로 골라 작은 실험을 한다
    "subset_seed": 0,
    "num_workers": 12,
    "amp": True,
    "seed": 42,
    "randaugment": False,
    "eval_every": 1,
    "max_train_batches": None,     # 테스트·속도 점검용
    "class_balance_power": 0.0,    # 표본 가중치 1 / 클래스 장수^power. 0은 자연 분포, 1은 클래스 균등
    "image_root": None,            # 사진 폴더. 없으면 dataset_dir. 분할 v2 변환기 출력은 union 빌드 폴더를 가리킨다
    "dataset_labels_sha256": None,  # W09-a: 분할 v2 변환기 출력 labels.csv의 기대 SHA
    # ---- W09-a(S15P31E101-434). 경로·SHA는 실행 때 `--set`으로 주고, 학습 매개변수는 커밋된 yaml에 둔다
    "init_checkpoint": None,       # 시작 가중치(best.pt). SHA와 그 run의 classes.json이 함께 필요하다
    "init_checkpoint_sha256": None,
    "init_classes_json": None,
    "init_extend_classes": False,  # W09-b(436): 시작 가중치 클래스 뒤에 신규 클래스를 붙여 헤드를 늘린다. 기존 행은 그대로 복사한다
    "det_crop_source": None,       # crop_source.jsonl(탐지 상자 대응 결과)
    "det_crop_source_sha256": None,
    "det_crop_prob": 0.0,          # 대응 상자가 있는 train 행이 탐지 크롭을 쓸 확률. 정답:탐지 1:1은 0.5, 3:1은 0.25
    "distill_teacher": None,       # v3 torch 체크포인트. 증류는 교사 클래스에 대응하는 logit에만 건다
    "distill_teacher_sha256": None,
    "distill_teacher_model": None,  # 교사 timm 모델 이름
    "distill_classes_json": None,  # 교사 run의 classes.json
    "distill_weight": 0.0,
    "distill_temperature": 2.0,
    "arm_stop_permille": None,     # 시작 모델의 val top-1보다 이 천분율 넘게 낮아지면 그 epoch 뒤 멈춘다
    "save_epoch_checkpoints": False,
    "torch_threads": None,         # torch 연산 스레드 수. W09-a 기능을 켜면 필수다(434 CPU 재발 방지 H2)
}

MERGES_CSV = Path(__file__).resolve().parents[1] / "datasets" / "aihub74_merges.csv"

# W09-a 기능을 켜는 경로 키. 하나라도 켜지면 데이터셋이 분할 v2 변환기 출력인지 확인한다(434 리뷰 F1)
W09A_SWITCHES = ("init_checkpoint", "det_crop_source", "distill_teacher")
# W09-a 팔 yaml(아래 키를 하나라도 가진 yaml)에서 `--set`으로 바꿀 수 있는 키. 학습 매개변수는 커밋된 yaml 값만 쓴다(리뷰 F2)
W09A_ARM_KEYS = ("det_crop_prob", "distill_weight", "distill_temperature", "distill_teacher_model", "arm_stop_permille",
                 "save_epoch_checkpoints")
W09A_SETTABLE = ("dataset_dir", "image_root", "dataset_labels_sha256", "init_checkpoint", "init_checkpoint_sha256",
                 "init_classes_json", "det_crop_source", "det_crop_source_sha256", "distill_teacher",
                 "distill_teacher_sha256", "distill_classes_json", "seed")
# 공유 GPU 서버(192코어)에서 학습 하나가 쓰는 CPU 스레드 합계 상한. `training.w09a.common.CPU_BUDGET`과 같은 값이다
# (434 CPU 재발 방지 Q-CPU-1 A). 이 스크립트는 단독 실행되므로 상수를 따로 둔다
TRAIN_CPU_BUDGET = 48
THREAD_ENV = ("OMP_NUM_THREADS", "MKL_NUM_THREADS", "OPENBLAS_NUM_THREADS", "NUMEXPR_NUM_THREADS")
VERIFY_ORT_THREADS = 8  # ONNX 검증은 2장뿐이라 적은 스레드로 충분하다(H3)
SHA_KEYS = ("dataset_labels_sha256", "init_checkpoint_sha256", "det_crop_source_sha256", "distill_teacher_sha256")


class ConfigError(ValueError):
    pass


def _coerce(key: str, value, default):
    """`--set lr=1e-4`처럼 YAML 1.1 규칙으로 문자열이 되는 숫자를 기본값의 타입에 맞춘다."""
    if isinstance(value, str) and isinstance(default, bool) is False and isinstance(default, (int, float)):
        try:
            return type(default)(float(value)) if isinstance(default, int) and float(value).is_integer() else float(value)
        except ValueError as e:
            raise ConfigError(f"{key}는 숫자여야 한다: {value!r}") from e
    return value


def load_config(path: Path, overrides: list[str]) -> dict:
    """yaml + `--set key=value`. yaml과 `--set` 모두 DEFAULTS에 없는 키는 거부한다(오타가 조용히 기본값으로 돌지 않게)."""
    cfg = dict(DEFAULTS)
    from_yaml = yaml.safe_load(path.read_text(encoding="utf-8")) or {}
    unknown = sorted(set(from_yaml) - set(DEFAULTS))
    if unknown:
        raise ConfigError(f"{path.name}에 알 수 없는 설정 키: {unknown}")
    cfg.update(from_yaml)
    arm = any(k in from_yaml for k in W09A_ARM_KEYS)
    for kv in overrides:
        k, _, v = kv.partition("=")
        if k not in DEFAULTS:
            raise ConfigError(f"알 수 없는 설정 키: {k}")
        if arm and k not in W09A_SETTABLE:
            raise ConfigError(f"W09-a 팔 설정에서는 경로·SHA·seed만 --set으로 바꾼다: {k}")
        cfg[k] = _coerce(k, yaml.safe_load(v), DEFAULTS[k])
    if not cfg["dataset_dir"]:
        raise ConfigError("dataset_dir가 필요하다")
    if not 0.0 <= float(cfg["class_balance_power"]) <= 1.0:
        raise ConfigError(f"class_balance_power는 0과 1 사이여야 한다: {cfg['class_balance_power']}")
    validate_w09a(cfg)
    cfg["name"] = cfg["name"] or path.stem
    return cfg


def validate_w09a(cfg: dict) -> None:
    """W09-a 키의 짝을 본다. 경로를 주면 SHA도 줘야 하고, 쓰지 않는 기능의 키는 비어 있어야 한다."""
    def need(*keys: str) -> None:
        missing = [k for k in keys if not cfg.get(k)]
        if missing:
            raise ConfigError(f"{keys[0]}에는 {missing}가 함께 필요하다")

    for key in SHA_KEYS:
        v = cfg[key]
        # `--set`의 YAML 해석은 숫자로만 된 16진 문자열을 수로 바꿀 수 있다. 그때는 따옴표로 다시 준다
        if v is not None and not (isinstance(v, str) and len(v) == 64 and all(c in "0123456789abcdef" for c in v)):
            raise ConfigError(f"{key}는 소문자 16진 64자 문자열이어야 한다(따옴표로 감싸 준다): {v!r}")
    if any(cfg[k] for k in W09A_SWITCHES):
        need("dataset_labels_sha256")
    if cfg["init_checkpoint"]:
        need("init_checkpoint", "init_checkpoint_sha256", "init_classes_json")
    if not isinstance(cfg["init_extend_classes"], bool):
        raise ConfigError(f"init_extend_classes는 true·false다: {cfg['init_extend_classes']!r}")
    if cfg["init_extend_classes"] and not cfg["init_checkpoint"]:
        raise ConfigError("init_extend_classes는 시작 가중치(init_checkpoint)가 있어야 한다")
    prob = float(cfg["det_crop_prob"])
    if not 0.0 <= prob <= 1.0:
        raise ConfigError(f"det_crop_prob는 0과 1 사이여야 한다: {prob}")
    if prob > 0 or cfg["det_crop_source"]:
        need("det_crop_source", "det_crop_source_sha256")
    if float(cfg["distill_weight"]) < 0 or float(cfg["distill_temperature"]) <= 0:
        raise ConfigError("distill_weight는 0 이상, distill_temperature는 0보다 커야 한다")
    if float(cfg["distill_weight"]) > 0:
        need("distill_teacher", "distill_teacher_sha256", "distill_teacher_model", "distill_classes_json")
    if cfg["arm_stop_permille"] is not None:
        if type(cfg["arm_stop_permille"]) is not int or cfg["arm_stop_permille"] < 0:
            raise ConfigError(f"arm_stop_permille은 0 이상의 정수다: {cfg['arm_stop_permille']}")
        if not cfg["init_checkpoint"]:
            raise ConfigError("arm_stop_permille은 시작 가중치(init_checkpoint)와 비교하므로 init_checkpoint가 필요하다")
    check_cpu_budget(cfg)


def check_cpu_budget(cfg: dict) -> None:
    """W09-a 기능을 켜면 `torch_threads`가 필요하고, 데이터 로더 + torch 스레드 + interop 1이 48을 넘으면 거부한다(H2).

    48 상한 대신 각 프로세스의 기본값(코어 수)으로 돌면 공유 서버 CPU를 다 쓰게 된다(2026-11-05 사고).
    """
    threads = cfg["torch_threads"]
    if threads is not None and (type(threads) is not int or threads < 1):
        raise ConfigError(f"torch_threads는 1 이상의 정수다: {threads!r}")
    if not any(cfg[k] for k in W09A_SWITCHES):
        return
    if threads is None:
        raise ConfigError("W09-a 학습은 torch_threads가 필요하다(공유 서버 CPU 상한). configs/w09a_*_w12.yaml을 쓴다")
    total = int(cfg["num_workers"]) + threads + 1
    if total > TRAIN_CPU_BUDGET:
        raise ConfigError(f"num_workers {cfg['num_workers']} + torch_threads {threads} + interop 1 = {total}이 "
                          f"CPU 상한 {TRAIN_CPU_BUDGET}을 넘는다")


def apply_threads(cfg: dict) -> dict:
    """torch 스레드를 설정 값으로 정하고, 결과에 남길 실행 때의 CPU 설정을 돌려준다."""
    if cfg["torch_threads"] is not None:
        torch.set_num_threads(cfg["torch_threads"])
        try:
            torch.set_num_interop_threads(1)
        except RuntimeError:  # 한 프로세스에서 이미 병렬 작업을 시작한 뒤에는 바꿀 수 없다(테스트에서 여러 번 학습할 때)
            pass
    return {"cpu_count": os.cpu_count(), "torch_threads": torch.get_num_threads(),
            "torch_interop_threads": torch.get_num_interop_threads(), "num_workers": cfg["num_workers"],
            "env": {k: os.environ.get(k) for k in THREAD_ENV}}


def sha256_file(path: str | Path) -> str:
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def pinned(path: str | Path, expected: str, what: str) -> Path:
    """파일 SHA가 기대값과 같을 때만 경로를 돌려준다. 다르면 학습 시작 전에 멈춘다."""
    path = Path(path)
    if not path.is_file():
        raise ConfigError(f"{what} 파일이 없다: {path}")
    actual = sha256_file(path)
    if actual != expected:
        raise ConfigError(f"{what} SHA {actual}가 기대값 {expected}와 다르다: {path}")
    return path


def check_v2_dataset(cfg: dict) -> dict[str, str]:
    """W09-a 기능이 켜지면 데이터셋이 분할 v2 변환기 출력인지 본다(434 리뷰 F1). 학습 폴더를 만들기 전에 부른다.

    labels.csv SHA 핀, stats.json의 `split_version`·`freeze_record_sha256`, test 행 0개, 봉인 경로가 아님을 확인한다.
    돌려주는 값은 결과 `pins`에 남길 SHA다.
    """
    if not any(cfg[k] for k in W09A_SWITCHES):
        return {}
    ml = str(Path(__file__).resolve().parents[1])
    if ml not in sys.path:  # 스크립트로 실행해도 `guard`를 읽는다
        sys.path.insert(0, ml)
    from guard.exit_codes import GuardError
    from guard.paths import reject_sealed

    dataset_dir = Path(cfg["dataset_dir"])
    try:
        reject_sealed(dataset_dir, cfg["image_root"], *[cfg[k] for k in (*W09A_SWITCHES, "init_classes_json",
                                                                         "distill_classes_json")])
    except GuardError as e:
        raise ConfigError(str(e)) from e
    pinned(dataset_dir / "labels.csv", cfg["dataset_labels_sha256"], "분할 v2 labels.csv")
    stats = json.loads((dataset_dir / "stats.json").read_text(encoding="utf-8"))
    if not stats.get("split_version") or not stats.get("freeze_record_sha256"):
        raise ConfigError("W09-a 학습은 분할 v2 변환기 출력만 받는다(stats.json에 split_version·freeze_record_sha256 없음)")
    with open(dataset_dir / "labels.csv", encoding="utf-8", newline="") as f:
        bad = sorted({r["split"] for r in csv.DictReader(f)} - {"train", "val"})
    if bad:
        raise ConfigError(f"W09-a 학습 데이터셋에 train·val이 아닌 행이 있다: {bad}")
    pins = {"dataset_labels_csv": cfg["dataset_labels_sha256"], "freeze_record": stats["freeze_record_sha256"]}
    for key in ("init_classes_json", "distill_classes_json"):
        if cfg[key]:
            pins[key] = sha256_file(cfg[key])
    return pins


def class_codes(path: str | Path) -> list[str]:
    """run의 classes.json(색인 순 목록) 또는 데이터셋 classes.json(코드 → 정보)에서 출력 순서의 코드를 읽는다."""
    doc = json.loads(Path(path).read_text(encoding="utf-8"))
    if isinstance(doc, dict):
        return sorted(doc)
    ordered = sorted(doc, key=lambda c: c["index"])
    if [c["index"] for c in ordered] != list(range(len(ordered))):
        raise ConfigError(f"classes.json의 index가 0부터 연속이 아니다: {path}")
    return [c["code"] for c in ordered]


def read_merges(path: Path = MERGES_CSV) -> dict[str, str]:
    with open(path, encoding="utf-8", newline="") as f:
        return {r["code"]: r["into"] for r in csv.DictReader(f)}


def teacher_index(teacher_codes: list[str], student_codes: list[str], merges: dict[str, str]) -> list[int]:
    """교사 출력 순서대로 대응하는 학생 색인. 병합으로 사라진 코드는 병합 뒤 코드로 맞춘다. 하나라도 없거나 겹치면 거부한다."""
    pos = {c: i for i, c in enumerate(student_codes)}
    mapped = [merges.get(c, c) for c in teacher_codes]
    missing = sorted(c for c in mapped if c not in pos)
    if missing:
        raise ConfigError(f"교사 클래스 {len(missing)}개가 학생 클래스에 없다: {missing[:5]}")
    if len(set(mapped)) != len(mapped):
        raise ConfigError("교사 클래스가 병합 뒤 같은 학생 클래스로 겹친다")
    return [pos[c] for c in mapped]


def read_det_crops(path: Path) -> dict[str, dict]:
    """crop_source.jsonl의 train 행을 work_path로 찾는다. 다른 분할의 행은 학습에 쓰지 않는다."""
    out: dict[str, dict] = {}
    with open(path, encoding="utf-8") as f:
        for line in f:
            if line.strip():
                r = json.loads(line)
                if r["split"] == "train":
                    out[r["work_path"]] = r
    return out


def use_det_crop(seed: int, epoch: int, index: int, prob: float) -> bool:
    """(seed, epoch, 행 색인)만으로 정하는 결정적 선택. 데이터 로더 worker 수와 무관하게 같다."""
    if prob <= 0:
        return False
    h = int.from_bytes(hashlib.sha1(f"{seed}:{epoch}:{index}".encode()).digest()[:8], "big")
    return h < prob * 2 ** 64


def below_by(base_correct: int, base_n: int, cur_correct: int, cur_n: int, permille: int) -> bool:
    """base − cur > permille/1000 (정수 계산, `guard.judge.diff_gt`와 같은 식)."""
    return 1000 * (base_correct * cur_n - cur_correct * base_n) > permille * base_n * cur_n


# ----------------------------------------------------------------------------- 데이터


@dataclass
class Row:
    path: str
    code: str
    split: str
    box: tuple[int, int, int, int] | None   # food 상자(작업본 좌표). 없으면 dish, 그것도 없으면 None
    size: tuple[int, int]
    det_box: tuple[int, int, int, int] | None = None  # 정답 상자와 대응된 탐지 상자(W09-a). train 행에만 붙는다


def read_labels(dataset_dir: Path) -> list[Row]:
    rows: list[Row] = []
    with open(dataset_dir / "labels.csv", encoding="utf-8") as f:
        for r in csv.DictReader(f):
            box = None
            for prefix in ("food", "dish"):
                vals = [r.get(f"{prefix}_{k}", "") for k in ("xmin", "ymin", "xmax", "ymax")]
                if all(v != "" for v in vals):
                    box = tuple(int(v) for v in vals)  # type: ignore[assignment]
                    break
            rows.append(Row(r["work_path"], r["code"], r["split"], box, (int(r["work_w"]), int(r["work_h"]))))
    return rows


def pick_subset(codes: list[str], n: int | None, seed: int) -> list[str]:
    """클래스 부분집합을 결정적으로 고른다. 같은 (n, seed)면 같은 클래스다."""
    if n is None or n >= len(codes):
        return sorted(codes)
    key = lambda c: hashlib.sha1(f"{seed}:{c}".encode()).hexdigest()  # noqa: E731
    return sorted(sorted(codes, key=key)[:n])


def crop_box(box: tuple[int, int, int, int] | None, size: tuple[int, int], margin: float) -> tuple[int, int, int, int]:
    """상자에 여백을 더해 이미지 범위 안으로 자른다. 상자가 없으면 전체."""
    w, h = size
    if box is None:
        return 0, 0, w, h
    x0, y0, x1, y1 = box
    mx, my = (x1 - x0) * margin, (y1 - y0) * margin
    cx0, cy0 = max(0, int(round(x0 - mx))), max(0, int(round(y0 - my)))
    cx1, cy1 = min(w, int(round(x1 + mx))), min(h, int(round(y1 + my)))
    if cx1 - cx0 < 8 or cy1 - cy0 < 8:  # 퇴화한 상자(라벨 오류)는 전체 사진으로 대신한다
        return 0, 0, w, h
    return cx0, cy0, cx1, cy1


def balance_weights(codes: list[str], power: float) -> list[float]:
    """표본마다 `1 / 클래스 장수^power`. 클래스 c가 뽑힐 기대 비율은 장수^(1-power)에 비례한다."""
    counts = Counter(codes)
    return [counts[c] ** -power for c in codes]


class BalancedDistributedSampler(Sampler[int]):
    """가중치대로 복원 추출한 epoch 순서를 rank별로 나눈다. 같은 (seed, epoch)면 모든 rank가 같은 순서에서 겹치지 않게 가져간다."""

    def __init__(self, weights: list[float], rank: int = 0, world_size: int = 1, seed: int = 0):
        self.weights = torch.as_tensor(weights, dtype=torch.double)
        self.rank, self.world_size, self.seed, self.epoch = rank, world_size, seed, 0
        self.num_samples = len(weights) // world_size  # rank마다 같은 수여야 DDP 단계 수가 맞는다

    def set_epoch(self, epoch: int) -> None:
        self.epoch = epoch

    def __iter__(self):
        g = torch.Generator().manual_seed(self.seed + self.epoch)
        idx = torch.multinomial(self.weights, self.num_samples * self.world_size, replacement=True, generator=g)
        return iter(idx[self.rank::self.world_size].tolist())

    def __len__(self) -> int:
        return self.num_samples


def model_normalization(model: nn.Module) -> tuple[tuple[float, ...], tuple[float, ...]]:
    """사전학습 설정의 평균·표준편차. 설정이 없는 모델은 ImageNet 값이다."""
    cfg = getattr(model, "pretrained_cfg", None) or {}
    return tuple(cfg.get("mean", IMAGENET_MEAN)), tuple(cfg.get("std", IMAGENET_STD))


def build_transforms(img_size: int, train: bool, randaugment: bool,
                     mean: tuple[float, ...] = IMAGENET_MEAN, std: tuple[float, ...] = IMAGENET_STD) -> T.Compose:
    norm = T.Normalize(mean, std)
    if train:
        ops: list = [T.RandomResizedCrop(img_size, scale=(0.6, 1.0), interpolation=T.InterpolationMode.BICUBIC),
                     T.RandomHorizontalFlip(), T.ColorJitter(0.2, 0.2, 0.2)]
        if randaugment:
            ops.append(T.RandAugment(num_ops=2, magnitude=5))
        return T.Compose(ops + [T.ToTensor(), norm])
    resize = int(round(img_size * 1.14))  # 짧은 변을 맞춘 뒤 중앙 크롭(ImageNet 관례 224/256)
    return T.Compose([T.Resize(resize, interpolation=T.InterpolationMode.BICUBIC), T.CenterCrop(img_size), T.ToTensor(), norm])


class FoodDataset(Dataset):
    """`det_prob`가 0보다 크면 색인에 epoch가 실려 온다(`EpochTaggedSampler`). 탐지 크롭 선택은 `use_det_crop`이 정한다."""

    def __init__(self, rows: list[Row], dataset_dir: Path, code_to_idx: dict[str, int], tfm: T.Compose, margin: float,
                 det_prob: float = 0.0, seed: int = 0):
        self.rows, self.dir, self.code_to_idx, self.tfm, self.margin = rows, dataset_dir, code_to_idx, tfm, margin
        self.det_prob, self.seed = det_prob, seed

    def __len__(self) -> int:
        return len(self.rows)

    def pick_box(self, tagged: int) -> tuple[int, tuple[int, int, int, int] | None]:
        epoch, i = divmod(tagged, len(self.rows))
        r = self.rows[i]
        if r.det_box is not None and use_det_crop(self.seed, epoch, i, self.det_prob):
            return i, r.det_box
        return i, r.box

    def __getitem__(self, tagged: int):
        i, box = self.pick_box(tagged) if self.det_prob > 0 else (tagged, self.rows[tagged].box)
        r = self.rows[i]
        with Image.open(self.dir / r.path) as im:
            im = im.convert("RGB").crop(crop_box(box, r.size, self.margin))
            x = self.tfm(im)
        return x, self.code_to_idx[r.code]


class EpochTaggedSampler(Sampler[int]):
    """안쪽 샘플러의 색인 i를 `epoch * n + i`로 바꾼다. worker가 데이터셋 사본을 들고 있어도 epoch를 알 수 있다."""

    def __init__(self, inner: Sampler | None, n: int, seed: int):
        self.inner, self.n, self.seed, self.epoch = inner, n, seed, 0

    def set_epoch(self, epoch: int) -> None:
        self.epoch = epoch
        if self.inner is not None and hasattr(self.inner, "set_epoch"):
            self.inner.set_epoch(epoch)

    def __iter__(self):
        if self.inner is None:  # 기존 shuffle=True와 같은 무작위 순서
            g = torch.Generator().manual_seed(self.seed + self.epoch)
            order = torch.randperm(self.n, generator=g).tolist()
        else:
            order = list(self.inner)
        return iter(self.epoch * self.n + i for i in order)

    def __len__(self) -> int:
        return len(self.inner) if self.inner is not None else self.n


def distill_loss(student_logits: torch.Tensor, teacher_logits: torch.Tensor, index: torch.Tensor, temperature: float) -> torch.Tensor:
    """T²·KL(softmax(t/T) ‖ softmax(s[index]/T)). 교사 클래스에 대응하는 학생 logit에만 기울기가 간다(427 T13)."""
    s = student_logits.float().index_select(1, index) / temperature
    t = teacher_logits.float() / temperature
    kl = nn.functional.kl_div(torch.log_softmax(s, dim=1), torch.log_softmax(t, dim=1), reduction="batchmean", log_target=True)
    return kl * temperature ** 2


def renormalize(x: torch.Tensor, src_mean, src_std, dst_mean, dst_std) -> torch.Tensor:
    """학생 정규화로 만든 입력을 교사 정규화로 바꾼다. 같은 크롭·증강 사진을 교사가 자기 상수로 보게 한다."""
    def t(v):
        return torch.as_tensor(v, dtype=x.dtype, device=x.device).view(1, -1, 1, 1)
    return (x * t(src_std) + t(src_mean) - t(dst_mean)) / t(dst_std)


# ----------------------------------------------------------------------------- 학습


def set_seed(seed: int) -> None:
    random.seed(seed)
    np.random.seed(seed)
    torch.manual_seed(seed)
    torch.cuda.manual_seed_all(seed)


def cosine_with_warmup(step: int, total: int, warmup: int) -> float:
    if step < warmup:
        return (step + 1) / max(1, warmup)
    progress = (step - warmup) / max(1, total - warmup)
    return 0.5 * (1 + math.cos(math.pi * min(1.0, progress)))


def set_backbone_trainable(model: nn.Module, trainable: bool) -> None:
    head_params = {id(p) for p in model.get_classifier().parameters()}
    for p in model.parameters():
        if id(p) not in head_params:
            p.requires_grad_(trainable)


@torch.no_grad()
def evaluate(model: nn.Module, loader: DataLoader, device: torch.device, amp: bool) -> dict:
    model.eval()
    correct1 = correct5 = n = 0
    confusion: dict[tuple[int, int], int] = defaultdict(int)
    for x, y in loader:
        x, y = x.to(device, non_blocking=True).to(memory_format=torch.channels_last), y.to(device)
        with torch.autocast(device.type, dtype=torch.bfloat16, enabled=amp and device.type == "cuda"):
            logits = model(x)
        top5 = logits.float().topk(min(5, logits.shape[1]), dim=1).indices  # 클래스가 5개 미만인 작은 실험도 돈다
        correct1 += (top5[:, 0] == y).sum().item()
        correct5 += (top5 == y[:, None]).any(dim=1).sum().item()
        n += y.numel()
        for t, p in zip(y.tolist(), top5[:, 0].tolist()):
            if t != p:
                confusion[(t, p)] += 1
    return {"top1": correct1 / max(1, n), "top5": correct5 / max(1, n), "n": n, "correct1": correct1,
            "confusion_top": sorted(confusion.items(), key=lambda kv: -kv[1])[:20]}


def export_onnx(model: nn.Module, img_size: int, path: Path) -> None:
    model = model.eval().float().cpu()
    dummy = torch.randn(1, 3, img_size, img_size)
    torch.onnx.export(model, dummy, str(path), input_names=["image"], output_names=["logits"],
                      dynamic_axes={"image": {0: "batch"}, "logits": {0: "batch"}}, opset_version=17, dynamo=False)


def verify_onnx(model: nn.Module, onnx_path: Path, img_size: int) -> float:
    """PyTorch와 onnxruntime 출력의 최대 차이를 돌려준다. 완료 조건: 1장 추론이 되고 차이가 작다."""
    import onnxruntime as ort

    model = model.eval().float().cpu()
    x = torch.randn(2, 3, img_size, img_size)  # 배치 2로 동적 배치 축도 함께 확인한다
    with torch.no_grad():
        ref = model(x).numpy()
    opts = ort.SessionOptions()
    opts.intra_op_num_threads, opts.inter_op_num_threads = VERIFY_ORT_THREADS, 1  # 기본값은 코어 수다(H3)
    sess = ort.InferenceSession(str(onnx_path), sess_options=opts, providers=["CPUExecutionProvider"])
    out = sess.run(None, {"image": x.numpy()})[0]
    assert out.shape == ref.shape, f"ONNX 출력 모양 {out.shape} ≠ {ref.shape}"
    return float(np.abs(out - ref).max())


@dataclass
class Dist:
    rank: int = 0
    world_size: int = 1
    local_rank: int = 0

    @property
    def enabled(self) -> bool:
        return self.world_size > 1

    @property
    def main(self) -> bool:
        return self.rank == 0

    def barrier(self) -> None:
        if self.enabled:
            dist.barrier()


def init_distributed() -> tuple[Dist, torch.device]:
    """torchrun이 준 환경 변수로 프로세스 그룹을 연다. 없으면 단일 프로세스다."""
    d = Dist(int(os.environ.get("RANK", 0)), int(os.environ.get("WORLD_SIZE", 1)), int(os.environ.get("LOCAL_RANK", 0)))
    if not d.enabled:
        return d, torch.device("cuda" if torch.cuda.is_available() else "cpu")
    cuda = torch.cuda.is_available()
    # rank 0이 epoch마다 혼자 평가하는 동안 다른 rank가 barrier에서 기다리므로 기본 제한 시간보다 길게 둔다
    dist.init_process_group("nccl" if cuda else "gloo", timeout=timedelta(hours=2))
    if cuda:
        torch.cuda.set_device(d.local_rank)
        return d, torch.device("cuda", d.local_rank)
    return d, torch.device("cpu")


def train(cfg: dict, out_root: Path) -> dict | None:
    """학습하고 rank 0에서 결과를 돌려준다. 분산 학습의 다른 rank는 None을 돌려준다."""
    d, device = init_distributed()
    try:
        return _train(cfg, out_root, d, device)
    finally:
        if d.enabled:
            dist.destroy_process_group()


def make_model(cfg: dict, codes: list[str]) -> nn.Module:
    """학생 모델. 시작 가중치가 있으면 클래스 순서와 SHA를 대조한 뒤 그대로 싣는다(헤드 포함, strict).

    `init_extend_classes`면 시작 가중치 클래스가 학습 클래스의 앞부분과 같아야 하고, 뒤에 붙은 신규 클래스만큼 분류 헤드를
    늘린다(436 T15). 기존 출력 행의 가중치·편향은 그대로 복사하고, 신규 행은 timm 기본 초기화(seed 고정)를 둔다.
    """
    import timm

    model = timm.create_model(cfg["model"], pretrained=cfg.get("pretrained", True), num_classes=len(codes))
    if cfg["init_checkpoint"]:
        init_codes = class_codes(cfg["init_classes_json"])
        if cfg.get("init_extend_classes"):
            if len(init_codes) >= len(codes) or codes[:len(init_codes)] != init_codes:
                raise ConfigError("시작 가중치의 classes.json 순서가 학습 클래스의 앞부분과 다르거나 신규 클래스가 없다")
        elif init_codes != codes:
            raise ConfigError("시작 가중치의 classes.json 순서가 학습 클래스와 다르다")
        ckpt = pinned(cfg["init_checkpoint"], cfg["init_checkpoint_sha256"], "시작 가중치")
        state = torch.load(ckpt, map_location="cpu", weights_only=True)
        if cfg.get("init_extend_classes"):
            state = extend_head(model, state, len(init_codes), len(codes))
        model.load_state_dict(state)
    return model


def extend_head(model: nn.Module, state: dict, n_old: int, n_new: int) -> dict:
    """분류 헤드 텐서만 첫 차원을 n_old → n_new로 늘린 state를 돌려준다. 다른 텐서의 모양이 다르면 거부한다."""
    head = model.pretrained_cfg.get("classifier") if hasattr(model, "pretrained_cfg") else None
    if not head:
        raise ConfigError("모델의 분류 헤드 이름을 알 수 없다(pretrained_cfg.classifier)")
    current = model.state_dict()
    out, grown = dict(state), []
    for k, v in state.items():
        if k not in current or current[k].shape == v.shape:
            continue
        if not k.startswith(head + ".") or v.shape[0] != n_old or current[k].shape[0] != n_new or v.shape[1:] != current[k].shape[1:]:
            raise ConfigError(f"헤드가 아닌 텐서의 모양이 다르다: {k} {tuple(v.shape)} → {tuple(current[k].shape)}")
        new = current[k].clone()
        new[:n_old] = v
        out[k] = new
        grown.append(k)
    if not grown:
        raise ConfigError("늘릴 분류 헤드 텐서가 없다")
    return out


def _train(cfg: dict, out_root: Path, d: Dist, device: torch.device) -> dict | None:
    import timm
    from torch.nn.parallel import DistributedDataParallel as DDP

    set_seed(cfg["seed"] + d.rank)  # 모델 초기값은 DDP가 rank 0 값으로 맞추고, 증강 난수만 rank마다 다르다
    check_cpu_budget(cfg)  # dict 설정을 바로 넘긴 경우에도 시작 전에 막는다
    runtime = apply_threads(cfg)
    v2_pins = check_v2_dataset(cfg)
    dataset_dir = Path(cfg["dataset_dir"])
    out = out_root / cfg["name"]
    out.mkdir(parents=True, exist_ok=True)
    if d.main:
        logging.getLogger().addHandler(logging.FileHandler(out / "train.log", encoding="utf-8"))
        (out / "config.yaml").write_text(yaml.safe_dump(cfg, allow_unicode=True, sort_keys=False), encoding="utf-8")
    else:
        log.setLevel(logging.WARNING)

    rows = read_labels(dataset_dir)
    all_classes = json.loads((dataset_dir / "classes.json").read_text(encoding="utf-8"))
    stats = json.loads((dataset_dir / "stats.json").read_text(encoding="utf-8"))
    if (dataset_dir / "BUILDING").exists():
        raise ConfigError("데이터셋 생성이 완료되지 않았다")
    expected_exif = stats.get("preprocessing", {}).get("exif_transpose", False)
    if not isinstance(cfg["exif_transpose"], bool) or cfg["exif_transpose"] != expected_exif:
        raise ConfigError("exif_transpose가 데이터셋 전처리 정책과 다르다")
    dataset_version = stats.get("dataset_version")
    missing = sorted({r.code for r in rows} - set(all_classes))
    if missing:  # 학습이 끝난 뒤가 아니라 시작할 때 실패해야 한다
        raise ConfigError(f"labels.csv에 있는데 classes.json에 없는 코드 {len(missing)}개: {missing[:5]}")
    codes = pick_subset(sorted({r.code for r in rows}), cfg["subset_classes"], cfg["subset_seed"])
    code_to_idx = {c: i for i, c in enumerate(codes)}
    rows = [r for r in rows if r.code in code_to_idx]
    by_split = {s: [r for r in rows if r.split == s] for s in ("train", "val", "test")}
    log.info("장치 %s | rank %d/%d | 클래스 %d | train %d / val %d / test %d", device, d.rank, d.world_size, len(codes),
             *(len(by_split[s]) for s in ("train", "val", "test")))
    pins: dict[str, str] = dict(v2_pins)  # 결과에 남길 W09-a 입력 SHA. 대조는 모두 학습 시작 전에 끝낸다

    det_prob = float(cfg["det_crop_prob"])
    if cfg["det_crop_source"]:
        det = read_det_crops(pinned(cfg["det_crop_source"], cfg["det_crop_source_sha256"], "탐지 크롭 원천"))
        attached = 0
        for r in by_split["train"]:
            hit = det.get(r.path)
            if hit is None:
                continue
            if hit["code"] != r.code:
                raise ConfigError(f"탐지 크롭 원천의 코드가 labels.csv와 다르다: {r.path}")
            r.det_box = tuple(int(v) for v in hit["det_box"])  # type: ignore[assignment]
            attached += 1
        if attached != len(det):
            raise ConfigError(f"탐지 크롭 원천 train 행 {len(det)}개 중 {len(det) - attached}개가 학습 행에 없다")
        pins["det_crop_source"] = cfg["det_crop_source_sha256"]
        log.info("탐지 크롭 원천: train %d행에 대응 상자, 선택 확률 %.2f", attached, det_prob)

    model = make_model(cfg, codes)
    if cfg["init_checkpoint"]:
        pins["init_checkpoint"] = cfg["init_checkpoint_sha256"]
    model = model.to(device).to(memory_format=torch.channels_last)
    mean, std = model_normalization(model)

    teacher, teacher_idx, teacher_norm = None, None, None
    if float(cfg["distill_weight"]) > 0:
        t_codes = class_codes(cfg["distill_classes_json"])
        teacher_idx = torch.as_tensor(teacher_index(t_codes, codes, read_merges()), dtype=torch.long, device=device)
        teacher = timm.create_model(cfg["distill_teacher_model"], pretrained=False, num_classes=len(t_codes))
        teacher.load_state_dict(torch.load(pinned(cfg["distill_teacher"], cfg["distill_teacher_sha256"], "증류 교사"),
                                           map_location="cpu", weights_only=True))
        teacher = teacher.to(device).to(memory_format=torch.channels_last).eval().requires_grad_(False)
        teacher_norm = model_normalization(teacher)
        pins["distill_teacher"] = cfg["distill_teacher_sha256"]
        log.info("v3 증류: 교사 %d클래스, λ %.2f, T %.1f", len(t_codes), cfg["distill_weight"], cfg["distill_temperature"])

    power = float(cfg["class_balance_power"])
    if power > 0:
        train_sampler: Sampler | None = BalancedDistributedSampler(
            balance_weights([r.code for r in by_split["train"]], power), d.rank, d.world_size, cfg["seed"])
    elif d.enabled:
        train_sampler = DistributedSampler(by_split["train"], d.world_size, d.rank, shuffle=True, seed=cfg["seed"], drop_last=True)
    else:
        train_sampler = None  # 지금까지와 같은 shuffle=True
    if det_prob > 0:  # 탐지 크롭 선택에 epoch가 필요하므로 색인에 epoch를 싣는다
        train_sampler = EpochTaggedSampler(train_sampler, len(by_split["train"]), cfg["seed"])

    image_dir = Path(cfg["image_root"]) if cfg["image_root"] else dataset_dir
    mk = lambda split, train_mode, sampler=None: DataLoader(  # noqa: E731
        FoodDataset(by_split[split], image_dir, code_to_idx,
                    build_transforms(cfg["img_size"], train_mode, cfg["randaugment"], mean, std), cfg["crop_margin"],
                    det_prob if train_mode else 0.0, cfg["seed"]),
        batch_size=cfg["batch_size"], shuffle=train_mode and sampler is None, sampler=sampler, num_workers=cfg["num_workers"],
        pin_memory=device.type == "cuda", drop_last=train_mode, persistent_workers=cfg["num_workers"] > 0)
    train_loader = mk("train", True, train_sampler)
    # 분할 v2 변환기 출력에는 test 행이 없다(평가 사진은 학습 도구가 받지 않는다). 그때는 test 평가를 건너뛴다
    has_test = bool(by_split["test"])
    val_loader = mk("val", False) if d.main else None
    # 헤드 확장(436 리뷰 F1): 팔 중단과 best.pt 선택은 기존 클래스 val만 본다. 신규 클래스 val은 시작 가중치가 0점이라
    # 섞으면 기준이 낮아져 기존 클래스 회귀로 멈추지 못한다. 전체 val은 기록만 한다
    sel_loader = val_loader
    if cfg["init_extend_classes"] and d.main:
        init_set = set(class_codes(cfg["init_classes_json"]))
        by_split["val_sel"] = [r for r in by_split["val"] if r.code in init_set]
        sel_loader = mk("val_sel", False)
    test_loader = mk("test", False) if d.main and has_test else None

    def wrap() -> nn.Module:
        # 백본 동결 여부가 바뀌면 DDP가 동기화할 파라미터도 바뀌므로 그때마다 다시 감싼다
        if not d.enabled:
            return model
        return DDP(model, device_ids=[d.local_rank] if device.type == "cuda" else None)

    criterion = nn.CrossEntropyLoss(label_smoothing=cfg["label_smoothing"])
    optimizer = torch.optim.AdamW(model.parameters(), lr=cfg["lr"], weight_decay=cfg["weight_decay"])
    steps_per_epoch = len(train_loader) if cfg["max_train_batches"] is None else min(len(train_loader), cfg["max_train_batches"])
    total_steps, warmup_steps = steps_per_epoch * cfg["epochs"], steps_per_epoch * cfg["warmup_epochs"]
    scheduler = torch.optim.lr_scheduler.LambdaLR(optimizer, lambda s: cosine_with_warmup(s, total_steps, warmup_steps))
    amp = bool(cfg["amp"]) and device.type == "cuda"

    history, best = [], {"top1": -1.0, "epoch": -1}
    t_start = time.time()
    a0, stopped = None, None
    if cfg["arm_stop_permille"] is not None and d.main:
        # 시작 가중치 그대로의 val top-1이 팔 중단 기준(A0 FP)이다. 같은 loader라 분모가 같다
        ev0 = evaluate(model, sel_loader, device, amp)
        a0 = {"correct": ev0["correct1"], "n": ev0["n"], "top1": ev0["top1"]}
        log.info("시작 가중치 val top1 %.4f (%d/%d)", ev0["top1"], ev0["correct1"], ev0["n"])
    if cfg["arm_stop_permille"] is not None:
        d.barrier()
    trainable, net = None, model
    for epoch in range(cfg["epochs"]):
        if trainable != (epoch >= cfg["head_warmup_epochs"]):
            trainable = epoch >= cfg["head_warmup_epochs"]
            set_backbone_trainable(model, trainable)
            net = wrap()
        if train_sampler is not None and hasattr(train_sampler, "set_epoch"):
            train_sampler.set_epoch(epoch)
        net.train()
        loss_sum = seen = 0
        t0 = time.time()
        for i, (x, y) in enumerate(train_loader):
            if cfg["max_train_batches"] is not None and i >= cfg["max_train_batches"]:
                break
            x, y = x.to(device, non_blocking=True).to(memory_format=torch.channels_last), y.to(device, non_blocking=True)
            with torch.autocast(device.type, dtype=torch.bfloat16, enabled=amp):
                logits = net(x)
                loss = criterion(logits, y)
                if teacher is not None:
                    with torch.no_grad():
                        t_logits = teacher(renormalize(x, mean, std, *teacher_norm))
                    loss = loss + float(cfg["distill_weight"]) * distill_loss(logits, t_logits, teacher_idx,
                                                                             float(cfg["distill_temperature"]))
            optimizer.zero_grad(set_to_none=True)
            loss.backward()
            torch.nn.utils.clip_grad_norm_(model.parameters(), 5.0)
            optimizer.step()
            scheduler.step()
            loss_sum += loss.item() * y.numel()
            seen += y.numel()
            if i % 100 == 0:
                log.info("  epoch %d step %d/%d loss %.4f lr %.2e", epoch, i, steps_per_epoch, loss.item(), scheduler.get_last_lr()[0])
        rec = {"epoch": epoch, "train_loss": loss_sum / max(1, seen), "epoch_sec": round(time.time() - t0)}
        if d.main and ((epoch + 1) % cfg["eval_every"] == 0 or epoch == cfg["epochs"] - 1):
            ev = evaluate(model, val_loader, device, amp)
            rec.update({"val_top1": ev["top1"], "val_top5": ev["top5"]})
            rec["val_correct1"], rec["val_n"] = ev["correct1"], ev["n"]
            if sel_loader is not val_loader:
                ev = evaluate(model, sel_loader, device, amp)
                rec.update({"val_existing_top1": ev["top1"], "val_existing_correct1": ev["correct1"], "val_existing_n": ev["n"]})
            if ev["top1"] > best["top1"]:
                best = {"top1": ev["top1"], "epoch": epoch}
                torch.save(model.state_dict(), out / "best.pt")
            if a0 is not None and below_by(a0["correct"], a0["n"], ev["correct1"], ev["n"], cfg["arm_stop_permille"]):
                stopped = {"reason": "arm_below_a0", "epoch": epoch}
                log.warning("val top1 %d/%d가 시작 가중치 %d/%d보다 %d‰ 넘게 낮아 멈춘다", ev["correct1"], ev["n"],
                            a0["correct"], a0["n"], cfg["arm_stop_permille"])
        if d.main and cfg["save_epoch_checkpoints"]:
            torch.save(model.state_dict(), out / f"ckpt-e{epoch}.pt")
            rec["ckpt_sha256"] = sha256_file(out / f"ckpt-e{epoch}.pt")
        d.barrier()
        if d.main:
            history.append(rec)
            log.info("epoch %d: %s", epoch, {k: (round(v, 4) if isinstance(v, float) else v) for k, v in rec.items()})
            (out / "history.json").write_text(json.dumps(history, indent=1), encoding="utf-8")
        if _stop_everywhere(stopped is not None, d, device):
            break

    if not d.main:
        return None
    model.load_state_dict(torch.load(out / "best.pt", map_location=device))
    test = evaluate(model, test_loader, device, amp) if has_test else {"top1": None, "top5": None, "n": 0, "confusion_top": []}
    idx_to_code = {i: c for c, i in code_to_idx.items()}
    confusion = [{"true": idx_to_code[t], "pred": idx_to_code[p], "true_name": all_classes[idx_to_code[t]]["name"],
                  "pred_name": all_classes[idx_to_code[p]]["name"], "count": n} for (t, p), n in test["confusion_top"]]

    export_onnx(model, cfg["img_size"], out / "model.onnx")
    onnx_diff = verify_onnx(model, out / "model.onnx", cfg["img_size"])
    (out / "classes.json").write_text(json.dumps([{"index": i, "code": c, **all_classes[c]} for i, c in enumerate(codes)],
                                                 ensure_ascii=False, indent=1), encoding="utf-8")
    (out / "preprocess.json").write_text(json.dumps({
        "input_size": cfg["img_size"], "resize_short": int(round(cfg["img_size"] * 1.14)), "center_crop": cfg["img_size"],
        "interpolation": "bicubic", "mean": mean, "std": std, "exif_transpose": cfg["exif_transpose"],
        "color": "RGB", "layout": "NCHW", "output": "logits",
        # 학습·평가는 라벨 상자(food, 없으면 dish, 없으면 전체)에 여백을 더해 크롭한 사진을 썼다. 서빙 입력에는 상자가
        # 없으므로 이 값은 적용 대상이 아니라 "학습 조건"의 기록이다. 서빙은 전체 사진(또는 외부가 준 영역)을 넣는다.
        "training_crop": {"box_source": ["food", "dish", "full"], "margin": cfg["crop_margin"]},
        "serving_note": "no box at serving: feed the full image; accuracy may be lower than the box-cropped test set"},
        indent=1), encoding="utf-8")
    result = {"name": cfg["name"], "model": cfg["model"], "img_size": cfg["img_size"], "classes": len(codes),
              "best_val_top1": best["top1"], "best_epoch": best["epoch"], "test_top1": test["top1"], "test_top5": test["top5"],
              "test_n": test["n"], "test_input": "label-box crop + margin", "onnx_max_abs_diff": onnx_diff,
              "elapsed_min": round((time.time() - t_start) / 60, 1), "confusion_top20": confusion, "dataset_version": dataset_version,
              "world_size": d.world_size, "global_batch_size": cfg["batch_size"] * d.world_size,
              "a0_val": a0, "stopped": stopped, "pins": pins, "runtime": runtime,
              "init_new_codes": codes[len(class_codes(cfg["init_classes_json"])):] if cfg["init_extend_classes"] else []}
    (out / "result.json").write_text(json.dumps(result, ensure_ascii=False, indent=1), encoding="utf-8")
    log.info("완료: val top1 %.4f (epoch %d) | test top1 %s top5 %s | onnx diff %.2e | %.1f분",
             best["top1"], best["epoch"], test["top1"], test["top5"], onnx_diff, result["elapsed_min"])
    _log_to_mlflow(cfg, out, result, history)
    return result


def _stop_everywhere(flag: bool, d: Dist, device: torch.device) -> bool:
    """rank 0의 중단 판단을 모든 rank에 알린다. 단일 프로세스면 그대로다."""
    if not d.enabled:
        return flag
    t = torch.tensor([1 if flag else 0], device=device)
    dist.broadcast(t, src=0)
    return bool(t.item())


def run_tags(cfg: dict, result: dict) -> dict[str, str]:
    """MLflow run 태그. 데이터셋 `labels.csv` SHA는 모든 run에 남긴다. 승인 쌍을 합친 입력(`stats.json`의 `correction` 절,
    `ml/datasets/correction_compose.py`)이면 승인 쌍 데이터셋 버전과 입력 SHA도 남긴다(S15P31E101-760).
    """
    dataset_dir = Path(cfg["dataset_dir"])
    tags = {"dataset_version": result["dataset_version"] or "", "split": "stratified by class",
            "dataset_labels_sha256": sha256_file(dataset_dir / "labels.csv")}
    stats = json.loads((dataset_dir / "stats.json").read_text(encoding="utf-8"))
    correction = stats.get("correction")
    if isinstance(correction, dict):
        tags["correction_dataset_version"] = str(correction.get("dataset_version") or "")
        tags["correction_input_sha256"] = str(correction.get("input_sha256") or "")
    return tags


def _log_to_mlflow(cfg: dict, out: Path, result: dict, history: list[dict]) -> None:
    uri = os.environ.get("MLFLOW_TRACKING_URI")
    if not uri:
        log.info("MLFLOW_TRACKING_URI 없음: MLflow 기록 건너뜀")
        return
    try:
        import mlflow

        mlflow.set_tracking_uri(uri)
        mlflow.set_experiment("vision-classifier")
        with mlflow.start_run(run_name=cfg["name"]):
            mlflow.log_params({k: v for k, v in cfg.items() if k != "name"})
            mlflow.set_tags(run_tags(cfg, result))
            for h in history:
                mlflow.log_metrics({k: v for k, v in h.items() if k != "epoch" and isinstance(v, (int, float))}, step=h["epoch"])
            mlflow.log_metrics({k: result[k] for k in ("test_top1", "test_top5", "onnx_max_abs_diff") if result[k] is not None})
            for name in ("config.yaml", "result.json", "history.json"):
                mlflow.log_artifact(str(out / name))
            # 추론 서버는 `models:/<이름>/<버전>` 하나로 받으므로(ai/app/model_loader.py) 모델과 짝 파일을 같은 폴더에 둔다
            for name in ("model.onnx", "classes.json", "preprocess.json"):
                mlflow.log_artifact(str(out / name), artifact_path="model")
        log.info("MLflow 기록 완료 (%s)", uri)
    except Exception as e:  # noqa: BLE001 - 서버가 죽어 있어도 학습 결과는 유효하다
        log.warning("MLflow 기록 실패(%s): %s", uri, e)


def main(argv: list[str] | None = None) -> int:
    p = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    p.add_argument("--config", required=True, type=Path)
    p.add_argument("--out", required=True, type=Path, help="run 출력 루트. 그 아래 <name>/ 생성")
    p.add_argument("--set", nargs="*", default=[], help="설정 덮어쓰기 key=value (예: epochs=1)")
    a = p.parse_args(argv)
    logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s %(message)s", stream=sys.stdout)
    try:
        cfg = load_config(a.config, a.set)
    except ConfigError as e:
        log.error("%s", e)
        return 2
    try:
        train(cfg, a.out)
    except ConfigError as e:  # 학습 시작 단계의 입력 불일치도 설정 거부와 같은 종료 코드다(434 리뷰 F9)
        log.error("%s", e)
        return 2
    return 0


if __name__ == "__main__":
    sys.exit(main())

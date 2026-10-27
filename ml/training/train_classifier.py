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
}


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
    for kv in overrides:
        k, _, v = kv.partition("=")
        if k not in DEFAULTS:
            raise ConfigError(f"알 수 없는 설정 키: {k}")
        cfg[k] = _coerce(k, yaml.safe_load(v), DEFAULTS[k])
    if not cfg["dataset_dir"]:
        raise ConfigError("dataset_dir가 필요하다")
    if not 0.0 <= float(cfg["class_balance_power"]) <= 1.0:
        raise ConfigError(f"class_balance_power는 0과 1 사이여야 한다: {cfg['class_balance_power']}")
    cfg["name"] = cfg["name"] or path.stem
    return cfg


# ----------------------------------------------------------------------------- 데이터


@dataclass
class Row:
    path: str
    code: str
    split: str
    box: tuple[int, int, int, int] | None   # food 상자(작업본 좌표). 없으면 dish, 그것도 없으면 None
    size: tuple[int, int]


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
    def __init__(self, rows: list[Row], dataset_dir: Path, code_to_idx: dict[str, int], tfm: T.Compose, margin: float):
        self.rows, self.dir, self.code_to_idx, self.tfm, self.margin = rows, dataset_dir, code_to_idx, tfm, margin

    def __len__(self) -> int:
        return len(self.rows)

    def __getitem__(self, i: int):
        r = self.rows[i]
        with Image.open(self.dir / r.path) as im:
            im = im.convert("RGB").crop(crop_box(r.box, r.size, self.margin))
            x = self.tfm(im)
        return x, self.code_to_idx[r.code]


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
    return {"top1": correct1 / max(1, n), "top5": correct5 / max(1, n), "n": n,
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
    sess = ort.InferenceSession(str(onnx_path), providers=["CPUExecutionProvider"])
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


def _train(cfg: dict, out_root: Path, d: Dist, device: torch.device) -> dict | None:
    import timm
    from torch.nn.parallel import DistributedDataParallel as DDP

    set_seed(cfg["seed"] + d.rank)  # 모델 초기값은 DDP가 rank 0 값으로 맞추고, 증강 난수만 rank마다 다르다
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

    model = timm.create_model(cfg["model"], pretrained=cfg.get("pretrained", True), num_classes=len(codes))
    model = model.to(device).to(memory_format=torch.channels_last)
    mean, std = model_normalization(model)

    power = float(cfg["class_balance_power"])
    if power > 0:
        train_sampler: Sampler | None = BalancedDistributedSampler(
            balance_weights([r.code for r in by_split["train"]], power), d.rank, d.world_size, cfg["seed"])
    elif d.enabled:
        train_sampler = DistributedSampler(by_split["train"], d.world_size, d.rank, shuffle=True, seed=cfg["seed"], drop_last=True)
    else:
        train_sampler = None  # 지금까지와 같은 shuffle=True

    mk = lambda split, train_mode, sampler=None: DataLoader(  # noqa: E731
        FoodDataset(by_split[split], dataset_dir, code_to_idx,
                    build_transforms(cfg["img_size"], train_mode, cfg["randaugment"], mean, std), cfg["crop_margin"]),
        batch_size=cfg["batch_size"], shuffle=train_mode and sampler is None, sampler=sampler, num_workers=cfg["num_workers"],
        pin_memory=device.type == "cuda", drop_last=train_mode, persistent_workers=cfg["num_workers"] > 0)
    train_loader = mk("train", True, train_sampler)
    val_loader, test_loader = (mk("val", False), mk("test", False)) if d.main else (None, None)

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
                loss = criterion(net(x), y)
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
            if ev["top1"] > best["top1"]:
                best = {"top1": ev["top1"], "epoch": epoch}
                torch.save(model.state_dict(), out / "best.pt")
        d.barrier()
        if not d.main:
            continue
        history.append(rec)
        log.info("epoch %d: %s", epoch, {k: (round(v, 4) if isinstance(v, float) else v) for k, v in rec.items()})
        (out / "history.json").write_text(json.dumps(history, indent=1), encoding="utf-8")

    if not d.main:
        return None
    model.load_state_dict(torch.load(out / "best.pt", map_location=device))
    test = evaluate(model, test_loader, device, amp)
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
              "world_size": d.world_size, "global_batch_size": cfg["batch_size"] * d.world_size}
    (out / "result.json").write_text(json.dumps(result, ensure_ascii=False, indent=1), encoding="utf-8")
    log.info("완료: val top1 %.4f (epoch %d) | test top1 %.4f top5 %.4f | onnx diff %.2e | %.1f분",
             best["top1"], best["epoch"], test["top1"], test["top5"], onnx_diff, result["elapsed_min"])
    _log_to_mlflow(cfg, out, result, history)
    return result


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
            mlflow.set_tags({"dataset_version": result["dataset_version"] or "", "split": "stratified by class"})
            for h in history:
                mlflow.log_metrics({k: v for k, v in h.items() if k != "epoch"}, step=h["epoch"])
            mlflow.log_metrics({"test_top1": result["test_top1"], "test_top5": result["test_top5"], "onnx_max_abs_diff": result["onnx_max_abs_diff"]})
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
    train(cfg, a.out)
    return 0


if __name__ == "__main__":
    sys.exit(main())

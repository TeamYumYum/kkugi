"""음식 상자 탐지(S15P31E101-661).

탐지 모델은 열린 어휘 탐지기의 이미지 경로만 내보낸 ONNX다. 질의 임베딩이 모델 안에 상수로 들어 있어
토크나이저와 텍스트 모델이 필요 없다. 내보내기는 `ml/detection/serving/export.py`가 한다.
임계값·후처리·상한 같은 매개변수는 모델과 함께 온 `detector.json`에서만 읽는다. 여기에 다시 적지 않는다.
"""

from __future__ import annotations

import json
from dataclasses import dataclass
from pathlib import Path

import numpy as np
from PIL import Image

ARTIFACT_FILES = ("model.onnx", "detector.json")
INTRA_OP_THREADS = 2
BOX_DECIMALS = 4
# Spring과 맺은 계약의 영역 수 상한이다(docs/design/models/meal.md). detector.json의 상한은 이 안에서만 고른다.
MAX_REGIONS = 6
_POSTPROCESS = ("P0", "P3")
_RESIZE = ("stretch", "pad")
_RESAMPLE = {"bicubic": Image.Resampling.BICUBIC, "bilinear": Image.Resampling.BILINEAR}


@dataclass(frozen=True)
class DetectorConfig:
    input_size: int
    resize: str
    interpolation: str
    mean: tuple[float, float, float]
    std: tuple[float, float, float]
    threshold: float
    nms_iou: float
    min_side_ratio: float
    max_area: float
    postprocess: str
    max_boxes: int
    crop_margin: float

    @classmethod
    def from_json(cls, d: dict) -> "DetectorConfig":
        cfg = cls(
            input_size=int(d["input_size"]),
            resize=str(d["resize"]),
            interpolation=str(d["interpolation"]),
            mean=tuple(float(v) for v in d["mean"]),  # type: ignore[arg-type]
            std=tuple(float(v) for v in d["std"]),  # type: ignore[arg-type]
            threshold=float(d["threshold"]),
            nms_iou=float(d["nms_iou"]),
            min_side_ratio=float(d["min_side_ratio"]),
            max_area=float(d["max_area"]),
            postprocess=str(d["postprocess"]),
            max_boxes=int(d["max_boxes"]),
            crop_margin=float(d.get("crop_margin", 0.0)),
        )
        if cfg.resize not in _RESIZE or cfg.postprocess not in _POSTPROCESS or cfg.interpolation not in _RESAMPLE:
            raise ValueError("detector.json의 resize·postprocess·interpolation 값을 모른다")
        if cfg.input_size <= 0 or not 1 <= cfg.max_boxes <= MAX_REGIONS or not 0 < cfg.threshold < 1 or any(s == 0 for s in cfg.std):
            raise ValueError("detector.json의 숫자 값이 범위를 벗어난다")
        return cfg


@dataclass(frozen=True)
class Detection:
    """정방향 사진의 픽셀 좌표 상자."""

    x0: float
    y0: float
    x1: float
    y1: float
    score: float

    @property
    def area(self) -> float:
        return max(0.0, self.x1 - self.x0) * max(0.0, self.y1 - self.y0)


def preprocess(im: Image.Image, cfg: DetectorConfig) -> np.ndarray:
    size = cfg.input_size
    resample = _RESAMPLE[cfg.interpolation]
    if cfg.resize == "pad":
        scale = size / max(im.size)
        fitted = im.resize((max(1, round(im.width * scale)), max(1, round(im.height * scale))), resample)
        canvas = Image.new("RGB", (size, size), (128, 128, 128))
        canvas.paste(fitted, (0, 0))
    else:
        canvas = im.resize((size, size), resample)
    x = (np.asarray(canvas, dtype=np.float32) / 255.0 - np.array(cfg.mean, dtype=np.float32)) / np.array(
        cfg.std, dtype=np.float32
    )
    return x.transpose(2, 0, 1)[None]


def _intersection(a: Detection, b: Detection) -> float:
    return max(0.0, min(a.x1, b.x1) - max(a.x0, b.x0)) * max(0.0, min(a.y1, b.y1) - max(a.y0, b.y0))


def _iou(a: Detection, b: Detection) -> float:
    inter = _intersection(a, b)
    return inter / (a.area + b.area - inter + 1e-9)


def _nms(dets: list[Detection], iou: float) -> list[Detection]:
    kept: list[Detection] = []
    for d in sorted(dets, key=lambda d: -d.score):
        if all(_iou(d, k) <= iou for k in kept):
            kept.append(d)
    return kept


def _inside(inner: Detection, outer: Detection) -> bool:
    return inner.area > 0 and inner.area < outer.area and _intersection(inner, outer) / inner.area >= 0.8


def drop_groups_keep_outer(dets: list[Detection]) -> list[Detection]:
    """P3. 서로 겹치지 않는 상자 둘 이상을 품은 상자는 여러 그릇을 묶은 상자라 버린다. 남은 겹친 쌍은 바깥(그릇)을 남긴다."""
    groups = set()
    for i, outer in enumerate(dets):
        kids = [d for j, d in enumerate(dets) if j != i and _inside(d, outer)]
        if any(_intersection(a, b) == 0 for n, a in enumerate(kids) for b in kids[n + 1 :]):
            groups.add(i)
    kept = [d for i, d in enumerate(dets) if i not in groups]
    return [d for d in kept if not any(_inside(d, other) for other in kept if other is not d)]


def decode(logits: np.ndarray, pred_boxes: np.ndarray, size: tuple[int, int], cfg: DetectorConfig) -> list[Detection]:
    """모델 출력(패치×질의 로짓, 패치×(cx, cy, w, h))을 점수 내림차순 상자 목록으로 바꾼다. 상한까지 적용한다."""
    w, h = size
    scores = 1.0 / (1.0 + np.exp(-logits.astype(np.float64).max(axis=1)))
    keep = scores > cfg.threshold
    sx, sy = (max(w, h), max(w, h)) if cfg.resize == "pad" else (w, h)
    dets = []
    for (cx, cy, bw, bh), score in zip(pred_boxes[keep].astype(np.float64), scores[keep]):
        dets.append(Detection((cx - bw / 2) * sx, (cy - bh / 2) * sy, (cx + bw / 2) * sx, (cy + bh / 2) * sy, float(score)))
    out = []
    min_side = cfg.min_side_ratio * max(w, h)
    for d in _nms(dets, cfg.nms_iou):
        c = Detection(max(0.0, d.x0), max(0.0, d.y0), min(float(w), d.x1), min(float(h), d.y1), d.score)
        if c.x1 - c.x0 < min_side or c.y1 - c.y0 < min_side or c.area / (w * h) > cfg.max_area:
            continue
        out.append(c)
    if cfg.postprocess == "P3":
        out = drop_groups_keep_outer(out)
    return sorted(out, key=lambda d: -d.score)[: cfg.max_boxes]


def normalized_box(d: Detection, size: tuple[int, int]) -> tuple[float, float, float, float]:
    """(x, y, width, height). 정방향 사진의 너비·높이를 1로 본 값이고 소수 4자리다. 반올림 뒤에도 사진 안에 든다."""
    w, h = size
    x0 = min(max(round(d.x0 / w, BOX_DECIMALS), 0.0), 1.0)
    y0 = min(max(round(d.y0 / h, BOX_DECIMALS), 0.0), 1.0)
    x1 = min(max(round(d.x1 / w, BOX_DECIMALS), 0.0), 1.0)
    y1 = min(max(round(d.y1 / h, BOX_DECIMALS), 0.0), 1.0)
    return x0, y0, round(x1 - x0, BOX_DECIMALS), round(y1 - y0, BOX_DECIMALS)


def crop_rect(d: Detection, size: tuple[int, int], margin: float) -> tuple[int, int, int, int]:
    w, h = size
    mx, my = (d.x1 - d.x0) * margin, (d.y1 - d.y0) * margin
    left, top = max(0, int(np.floor(d.x0 - mx))), max(0, int(np.floor(d.y0 - my)))
    right, bottom = min(w, int(np.ceil(d.x1 + mx))), min(h, int(np.ceil(d.y1 + my)))
    return left, top, max(left + 1, right), max(top + 1, bottom)


class Detector:
    """탐지 모델 폴더 하나를 연 추론기."""

    def __init__(self, folder: Path):
        import onnxruntime as ort

        self.config = DetectorConfig.from_json(json.loads((folder / "detector.json").read_text(encoding="utf-8")))
        options = ort.SessionOptions()
        options.intra_op_num_threads = INTRA_OP_THREADS
        options.inter_op_num_threads = 1
        self.session = ort.InferenceSession(str(folder / "model.onnx"), sess_options=options, providers=["CPUExecutionProvider"])
        self.input_name = self.session.get_inputs()[0].name

    def detect(self, im: Image.Image) -> list[Detection]:
        """`im`은 정방향 RGB 사진이다."""
        logits, boxes = self.session.run(None, {self.input_name: preprocess(im, self.config)})
        return decode(logits[0], boxes[0], im.size, self.config)

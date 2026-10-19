"""분류기 모델 폴더(`model.onnx` + `classes.json` + `preprocess.json`)를 열어 추론하는 공용 런타임.

평가(`eval_classifier.py`)와 게이트, 그리고 -88 서빙이 같은 전처리를 쓰게 하기 위해 학습 코드를 import하지 않고
`preprocess.json`만 따른다. 전처리 값의 뜻은 `ml/training/README.md`에 있다.
"""

from __future__ import annotations

import json
from dataclasses import dataclass
from pathlib import Path

import numpy as np
from PIL import Image, ImageOps

Box = tuple[int, int, int, int]  # xmin, ymin, xmax, ymax (이미지 픽셀)


class ModelFolderError(ValueError):
    pass


@dataclass
class Preprocess:
    input_size: int
    resize_short: int
    center_crop: int
    mean: tuple[float, float, float]
    std: tuple[float, float, float]
    exif_transpose: bool
    interpolation: str
    crop_margin: float  # training_crop.margin. 상자가 주어질 때만 쓴다

    @classmethod
    def from_json(cls, d: dict) -> "Preprocess":
        training_crop = d.get("training_crop") or {}
        return cls(
            input_size=int(d["input_size"]), resize_short=int(d["resize_short"]), center_crop=int(d["center_crop"]),
            mean=tuple(d["mean"]), std=tuple(d["std"]), exif_transpose=bool(d.get("exif_transpose", False)),
            interpolation=str(d.get("interpolation", "bicubic")),
            crop_margin=float(training_crop.get("margin", d.get("crop_margin", 0.0))),
        )

    def _resample(self) -> Image.Resampling:
        return {"bicubic": Image.Resampling.BICUBIC, "bilinear": Image.Resampling.BILINEAR}.get(
            self.interpolation, Image.Resampling.BICUBIC)

    def crop_box(self, box: Box, size: tuple[int, int]) -> Box:
        """상자에 여백을 더해 이미지 범위로 자른다. 학습(`train_classifier.crop_box`)과 같은 규칙."""
        w, h = size
        x0, y0, x1, y1 = box
        mx, my = (x1 - x0) * self.crop_margin, (y1 - y0) * self.crop_margin
        cx0, cy0 = max(0, int(round(x0 - mx))), max(0, int(round(y0 - my)))
        cx1, cy1 = min(w, int(round(x1 + mx))), min(h, int(round(y1 + my)))
        if cx1 - cx0 < 8 or cy1 - cy0 < 8:
            return 0, 0, w, h
        return cx0, cy0, cx1, cy1

    def __call__(self, im: Image.Image, box: Box | None = None) -> np.ndarray:
        """PIL 이미지 → (1, 3, H, W) float32. 상자가 있으면 여백을 더해 크롭한 뒤 짧은 변 리사이즈·중앙 크롭."""
        if self.exif_transpose:
            im = ImageOps.exif_transpose(im)
        im = im.convert("RGB")
        if box is not None:
            im = im.crop(self.crop_box(box, im.size))
        # torchvision Resize(size=int)·CenterCrop과 픽셀 단위로 같게 한다(학습 평가와 서빙이 어긋나지 않도록).
        # Resize: 짧은 변을 size로, 긴 변은 int(size * 긴 / 짧) 버림. CenterCrop: 오프셋 round((H - c) / 2).
        w, h = im.size
        size = self.resize_short
        if w <= h:
            ow, oh = size, int(size * h / w)
        else:
            oh, ow = size, int(size * w / h)
        im = im.resize((max(1, ow), max(1, oh)), self._resample())
        c = self.center_crop
        left, top = int(round((im.width - c) / 2.0)), int(round((im.height - c) / 2.0))
        im = im.crop((left, top, left + c, top + c))
        x = (np.asarray(im, dtype=np.float32) / 255.0 - np.array(self.mean, dtype=np.float32)) / np.array(self.std, dtype=np.float32)
        return x.transpose(2, 0, 1)[None]


@dataclass
class ClassInfo:
    index: int
    code: str
    name: str
    serving_g: float | None
    kcal: float | None


class Classifier:
    """모델 폴더 하나를 연다. `predict_proba`는 softmax 확률(클래스 수 길이)을 돌려준다."""

    def __init__(self, folder: Path, providers: list[str] | None = None):
        import onnxruntime as ort

        folder = Path(folder)
        for name in ("model.onnx", "classes.json", "preprocess.json"):
            if not (folder / name).exists():
                raise ModelFolderError(f"모델 폴더에 {name}이 없다: {folder}")
        self.folder = folder
        self.preprocess = Preprocess.from_json(json.loads((folder / "preprocess.json").read_text(encoding="utf-8")))
        raw = json.loads((folder / "classes.json").read_text(encoding="utf-8"))
        self.classes = [ClassInfo(c["index"], c["code"], c["name"], c.get("serving_g"), (c.get("nutrition") or {}).get("kcal"))
                        for c in sorted(raw, key=lambda c: c["index"])]
        if [c.index for c in self.classes] != list(range(len(self.classes))):
            raise ModelFolderError("classes.json의 index가 0부터 연속이 아니다")
        self.session = ort.InferenceSession(str(folder / "model.onnx"), providers=providers or ["CPUExecutionProvider"])
        self.input_name = self.session.get_inputs()[0].name

    def predict_proba(self, images: list[Image.Image], boxes: list[Box | None] | None = None) -> np.ndarray:
        boxes = boxes or [None] * len(images)
        x = np.concatenate([self.preprocess(im, b) for im, b in zip(images, boxes)], axis=0)
        logits = self.session.run(None, {self.input_name: x})[0].astype(np.float64)
        logits -= logits.max(axis=1, keepdims=True)
        p = np.exp(logits)
        return p / p.sum(axis=1, keepdims=True)

    def topk(self, proba: np.ndarray, k: int = 3) -> list[list[tuple[ClassInfo, float]]]:
        k = min(k, proba.shape[1])
        out = []
        for row in proba:
            idx = np.argsort(-row)[:k]
            out.append([(self.classes[i], float(row[i])) for i in idx])
        return out

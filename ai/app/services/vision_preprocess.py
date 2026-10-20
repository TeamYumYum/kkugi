"""분류기 입력 전처리. 학습 산출물 `preprocess.json`만 따른다.

`ml/evaluation/classifier_runtime.py`(S15P31E101-87)와 같은 규칙이다. `ai/`는 별도 이미지라 `ml/`을 import할 수 없어 복제한다.
규칙: 짧은 변을 `resize_short`로(긴 변은 `int()` 버림, torchvision Resize와 동일) → `center_crop` 중앙 크롭(오프셋 `round()`) →
[0,1] → ImageNet 정규화 → NCHW float32. EXIF 회전은 `exif_transpose`가 true일 때만 적용한다(학습 데이터가 라벨 좌표 때문에 미적용).
"""

from __future__ import annotations

from dataclasses import dataclass

import numpy as np
from PIL import Image, ImageOps


@dataclass(frozen=True)
class Preprocess:
    input_size: int
    resize_short: int
    center_crop: int
    mean: tuple[float, float, float]
    std: tuple[float, float, float]
    exif_transpose: bool = False
    interpolation: str = "bicubic"

    @classmethod
    def from_json(cls, d: dict) -> "Preprocess":
        return cls(
            input_size=int(d["input_size"]),
            resize_short=int(d["resize_short"]),
            center_crop=int(d["center_crop"]),
            mean=tuple(float(v) for v in d["mean"]),  # type: ignore[arg-type]
            std=tuple(float(v) for v in d["std"]),  # type: ignore[arg-type]
            exif_transpose=bool(d.get("exif_transpose", False)),
            interpolation=str(d.get("interpolation", "bicubic")),
        )

    def _resample(self) -> Image.Resampling:
        return {"bicubic": Image.Resampling.BICUBIC, "bilinear": Image.Resampling.BILINEAR}.get(
            self.interpolation, Image.Resampling.BICUBIC
        )

    def __call__(self, im: Image.Image) -> np.ndarray:
        if self.exif_transpose:
            im = ImageOps.exif_transpose(im)
        im = im.convert("RGB")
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
        x = (np.asarray(im, dtype=np.float32) / 255.0 - np.array(self.mean, dtype=np.float32)) / np.array(
            self.std, dtype=np.float32
        )
        return x.transpose(2, 0, 1)[None]

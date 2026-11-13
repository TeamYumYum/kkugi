"""분류기 입력 전처리. 학습 산출물 `preprocess.json`만 따른다.

`ml/evaluation/classifier_runtime.py`(S15P31E101-87)와 같은 규칙이다. `ai/`는 별도 이미지라 `ml/`을 import할 수 없어 복제한다.
규칙: 짧은 변을 `resize_short`로(긴 변은 `int()` 버림, torchvision Resize와 동일) → `center_crop` 중앙 크롭(오프셋 `round()`) →
[0,1] → ImageNet 정규화 → NCHW float32. EXIF 회전은 `exif_transpose`가 true일 때만 적용한다(학습 데이터가 라벨 좌표 때문에 미적용).

서빙은 지연을 줄이려고 평가 런타임과 두 가지가 다르다(S15P31E101-669). 폰 원본(12MP) 전처리가 0.3초 걸렸기 때문이다.
- JPEG는 짧은 변이 `resize_short` 이상으로 남는 1/2·1/4·1/8 배율로 축소 디코드(`Image.draft`)한다. 픽셀 값만 조금 다르다.
- EXIF 회전은 리사이즈한 작은 사진에 적용한다. 짧은 변 규칙은 가로·세로를 바꿔도 같은 크기를 내므로 기하는 같다.
"""

from __future__ import annotations

from dataclasses import dataclass

import numpy as np
from PIL import Image

# EXIF 방향(0x0112) → 똑바로 세우는 변환. PIL `ImageOps.exif_transpose`와 같은 표다.
_ORIENTATION = 0x0112
_TRANSPOSE = {
    2: Image.Transpose.FLIP_LEFT_RIGHT,
    3: Image.Transpose.ROTATE_180,
    4: Image.Transpose.FLIP_TOP_BOTTOM,
    5: Image.Transpose.TRANSPOSE,
    6: Image.Transpose.ROTATE_270,
    7: Image.Transpose.TRANSVERSE,
    8: Image.Transpose.ROTATE_90,
}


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
        """`im`은 아직 디코드하지 않은 이미지여야 축소 디코드가 걸린다. 이미 디코드했거나 JPEG가 아니면 그대로 쓴다."""
        size = self.resize_short
        transpose = _TRANSPOSE.get(im.getexif().get(_ORIENTATION, 1)) if self.exif_transpose else None
        im.draft("RGB", (size, size))  # 두 변 모두 size 이상으로 남는 가장 작은 크기. 방향과 무관하게 짧은 변이 size 이상이다
        im = im.convert("RGB")
        w, h = im.size
        if w <= h:
            ow, oh = size, int(size * h / w)
        else:
            oh, ow = size, int(size * w / h)
        im = im.resize((max(1, ow), max(1, oh)), self._resample())
        if transpose is not None:
            im = im.transpose(transpose)
        c = self.center_crop
        left, top = int(round((im.width - c) / 2.0)), int(round((im.height - c) / 2.0))
        im = im.crop((left, top, left + c, top + c))
        x = (np.asarray(im, dtype=np.float32) / 255.0 - np.array(self.mean, dtype=np.float32)) / np.array(
            self.std, dtype=np.float32
        )
        return x.transpose(2, 0, 1)[None]

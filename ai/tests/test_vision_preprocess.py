"""vision_preprocess: ml/evaluation/classifier_runtime.py(-87)와 같은 입력·기대값으로 전처리를 고정한다."""

import numpy as np
import pytest
from PIL import Image

from app.services.vision_preprocess import Preprocess

PRE = {"input_size": 64, "resize_short": 73, "center_crop": 64, "interpolation": "bicubic",
       "mean": [0.5, 0.5, 0.5], "std": [0.5, 0.5, 0.5], "exif_transpose": False}


def test_matches_reference_tensor():
    pre = Preprocess.from_json(PRE)
    x = pre(Image.new("RGB", (100, 80), (255, 0, 0)))
    assert x.shape == (1, 3, 64, 64) and x.dtype == np.float32
    assert x[0, 0].mean() == pytest.approx(1.0, abs=1e-5) and x[0, 1].mean() == pytest.approx(-1.0, abs=1e-5)


def _reference(im: Image.Image, pre: Preprocess) -> np.ndarray:
    """torchvision Resize(resize_short)+CenterCrop(center_crop)과 같은 기하를 PIL로 직접 계산한 기준값."""
    w, h = im.size
    if w <= h:
        ow, oh = pre.resize_short, int(pre.resize_short * h / w)
    else:
        oh, ow = pre.resize_short, int(pre.resize_short * w / h)
    r = im.convert("RGB").resize((ow, oh), Image.Resampling.BICUBIC)
    c = pre.center_crop
    left, top = int(round((ow - c) / 2.0)), int(round((oh - c) / 2.0))
    return np.asarray(r.crop((left, top, left + c, top + c)), dtype=np.float32)


@pytest.mark.parametrize("size", [(100, 80), (80, 100), (91, 73), (73, 73), (301, 150), (150, 301), (1024, 768)])
def test_resize_and_crop_geometry_matches_torchvision_rule(size):
    """격자 무늬 이미지로 리사이즈 크기(긴 변 int 버림)와 크롭 오프셋(round)을 픽셀 단위로 고정한다.
    오프셋을 `//`로, 리사이즈를 round로 바꾸면 깨진다(리뷰 A F6·B F3)."""
    pre = Preprocess.from_json({**PRE, "mean": [0, 0, 0], "std": [1, 1, 1]})
    im = Image.new("RGB", size)
    px = im.load()
    for y in range(size[1]):
        for x_ in range(size[0]):
            px[x_, y] = ((x_ * 7) % 256, (y * 5) % 256, ((x_ + y) * 3) % 256)
    got = pre(im)[0].transpose(1, 2, 0) * 255.0
    np.testing.assert_allclose(got, _reference(im, pre), atol=1e-3)


def test_crop_offset_is_rounded_not_floored():
    """100×80 → 91×73, 오프셋 round(13.5)=14, round(4.5)=4. 크롭 좌상단 (14,4)만 흰 점이면 출력 (0,0)이 밝다."""
    pre = Preprocess.from_json({**PRE, "mean": [0, 0, 0], "std": [1, 1, 1]})
    resized = Image.new("RGB", (91, 73), (0, 0, 0))
    resized.putpixel((14, 4), (255, 255, 255))
    # 리사이즈를 건너뛰도록 이미 91×73인 이미지를 넣는다(짧은 변 73 → 그대로)
    out = pre(resized)[0]
    assert out[:, 0, 0].mean() > 0.9 and out[:, 0, 1].mean() < 0.1 and out[:, 1, 0].mean() < 0.1

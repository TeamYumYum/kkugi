"""vision_preprocess: ml/evaluation/classifier_runtime.py(-87)와 같은 입력·기대값으로 전처리를 고정한다.
JPEG 축소 디코드와 리사이즈 뒤 EXIF 회전(S15P31E101-669)은 전체 디코드 기준값과 가까운지만 본다."""

import io

import numpy as np
import pytest
from PIL import Image, ImageOps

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


def _full_decode_reference(data: bytes, pre: Preprocess) -> np.ndarray:
    """축소 디코드 없이 원본을 다 풀고, EXIF 회전 → 리사이즈 → 크롭 순서로 만든 0~255 HWC 기준값(669 이전 서빙)."""
    with Image.open(io.BytesIO(data)) as im:
        im.load()
        return _reference(ImageOps.exif_transpose(im), pre)


def _smooth(size: tuple[int, int]) -> Image.Image:
    """사진처럼 이웃 픽셀이 비슷한 무늬. 축소 디코드는 고주파를 잃으므로 격자 대신 쓴다."""
    w, h = size
    x = np.linspace(0, 1, w, dtype=np.float32)[None, :]
    y = np.linspace(0, 1, h, dtype=np.float32)[:, None]
    rgb = np.stack([128 + 100 * np.sin(6 * x + 3 * y), 128 + 100 * np.cos(4 * y - 2 * x), 255 * x * y], axis=-1)
    return Image.fromarray(np.clip(rgb, 0, 255).astype(np.uint8))


def _encode(im: Image.Image, fmt: str, orientation: int | None = None) -> bytes:
    buf = io.BytesIO()
    kwargs = {}
    if orientation is not None:
        exif = Image.Exif()
        exif[0x0112] = orientation
        kwargs["exif"] = exif.tobytes()
    im.save(buf, fmt, **({"quality": 95} if fmt == "JPEG" else {}), **kwargs)
    return buf.getvalue()


def _serve(data: bytes, pre: Preprocess) -> tuple[np.ndarray, tuple[int, int]]:
    """서빙(vision_service.predict)처럼 연 이미지를 그대로 넘긴다. 돌려준 크기는 디코드된 크기다."""
    with Image.open(io.BytesIO(data)) as im:
        x = pre(im)
        return x[0].transpose(1, 2, 0) * 255.0, im.size


EXIF_PRE = {**PRE, "mean": [0, 0, 0], "std": [1, 1, 1], "exif_transpose": True}


def test_large_jpeg_is_draft_decoded_close_to_full_decode():
    """2000×1500 JPEG, resize_short 73 → 1/8 배율(250×188, 올림)로 풀린다. 짧은 변은 73 아래로 내려가지 않는다."""
    pre = Preprocess.from_json(EXIF_PRE)
    data = _encode(_smooth((2000, 1500)), "JPEG")
    got, decoded = _serve(data, pre)
    assert decoded == (250, 188) and min(decoded) >= pre.resize_short
    assert np.abs(got - _full_decode_reference(data, pre)).mean() / 255.0 <= 0.02


@pytest.mark.parametrize("orientation", range(1, 9))
def test_exif_orientation_applied_after_resize_matches_transpose_first(orientation):
    """PNG는 축소 디코드가 없으므로 순서만 바뀐다. 기하는 같고 픽셀은 반올림 차이(2/255) 안이다."""
    pre = Preprocess.from_json(EXIF_PRE)
    data = _encode(_smooth((301, 150)), "PNG", orientation)
    got, _ = _serve(data, pre)
    np.testing.assert_allclose(got, _full_decode_reference(data, pre), atol=2.0)


def test_jpeg_orientation_6_rotates_quadrants():
    """방향 6(시계 방향 90° 돌려 보기): 저장된 사진의 왼쪽 위가 결과의 오른쪽 위로 간다."""
    pre = Preprocess.from_json({**EXIF_PRE, "resize_short": 64})
    stored = Image.new("RGB", (1600, 1200), (0, 0, 255))
    stored.paste((255, 0, 0), (0, 0, 800, 600))  # 왼쪽 위 빨강
    stored.paste((0, 255, 0), (800, 0, 1600, 600))  # 오른쪽 위 초록
    got, decoded = _serve(_encode(stored, "JPEG", 6), pre)
    assert decoded == (200, 150)
    top_right, bottom_right = got[8, -8], got[-8, -8]
    assert top_right[0] > 200 and top_right[1] < 60  # 빨강
    assert bottom_right[1] > 200 and bottom_right[0] < 60  # 초록

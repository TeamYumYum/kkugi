"""photo_fit_689: 세 맞춤 방식이 정의대로 입력을 만들고, 지표가 맞힌 수를 바르게 세는지 본다(플랜 T4~T7)."""

from __future__ import annotations

import numpy as np
import pytest
from PIL import Image

pytest.importorskip("onnxruntime")

from evaluation.classifier_runtime import Preprocess
from evaluation.photo_fit_689 import compare
from guard.exit_codes import GuardError

PRE = Preprocess.from_json({"input_size": 64, "resize_short": 73, "center_crop": 64, "interpolation": "bicubic",
                            "mean": [0.5, 0.5, 0.5], "std": [0.25, 0.25, 0.25], "exif_transpose": True,
                            "training_crop": {"margin": 0.1}})


def _photo(w: int, h: int, seed: int = 0) -> Image.Image:
    return Image.fromarray(np.random.default_rng(seed).integers(0, 256, (h, w, 3), dtype=np.uint8))


def test_center_matches_runtime():
    """T4: C는 서빙·평가 런타임과 같은 배열이다(전체 사진, 상자 크롭 모두)."""
    im = _photo(120, 90)
    got = compare.inputs_for(im, (10, 5, 80, 60), PRE)
    np.testing.assert_array_equal(got[("whole", "C")], PRE(im))
    np.testing.assert_array_equal(got[("gt", "C")], PRE(im, (10, 5, 80, 60)))


def test_pad_keeps_whole_photo():
    """T5: P는 긴 변을 입력 크기로 줄여 가운데 두고, 빈 곳은 정규화 뒤 0(평균색)이다."""
    im = Image.new("RGB", (200, 100), (255, 0, 0))
    x = compare.fit(im, PRE, "P")
    assert x.shape == (1, 3, 64, 64)
    assert np.all(x[:, :, :16] == 0) and np.all(x[:, :, 48:] == 0)  # 위아래 16줄씩 띠
    np.testing.assert_allclose(x[0, :, 16:48], np.broadcast_to(np.array([2.0, -2.0, -2.0])[:, None, None], (3, 32, 64)), atol=1e-5)


def test_squash_resizes_to_square():
    """T6: S는 비율을 무시하고 정사각형으로 줄인다."""
    im = _photo(200, 100, 1)
    expected = (np.asarray(im.resize((64, 64), Image.Resampling.BICUBIC), dtype=np.float32) / 255.0 - 0.5) / 0.25
    np.testing.assert_allclose(compare.fit(im, PRE, "S")[0], expected.transpose(2, 0, 1), atol=1e-6)


def test_metrics_counts():
    """T7: Top-k 맞힌 수와 C 대비 바뀐 사진 수."""
    truth = [0, 1, 2]
    c = np.array([[9, 1, 0, 0], [0, 1, 9, 0], [0, 0, 1, 9]], dtype=np.float32)  # 0번만 Top1, 1번·2번은 Top2
    p = np.array([[1, 9, 0, 0], [0, 9, 1, 0], [0, 0, 9, 1]], dtype=np.float32)  # 1번·2번 Top1, 0번은 Top2
    m = compare.metrics({"C": c, "P": p}, truth)
    assert m["C"] == {"top1": 1, "top3": 3, "top5": 3, "n": 3}
    assert m["P"] == {"top1": 2, "top3": 3, "top5": 3, "n": 3, "only_c": 1, "only_this": 2}


def test_window_slices_rows():
    """T1: offset부터 limit개를 자르고, offset 0·limit 없음이면 전체다."""
    rows = list(range(100))
    assert compare.window(rows, 32, 32, 32) == list(range(32, 64))
    assert compare.window(rows, 0, None, 32) == rows
    assert compare.window(rows, 96, 32, 32) == [96, 97, 98, 99]


def test_window_rejects_unaligned_offset():
    """T2: 배치 크기의 배수가 아니거나 음수인 offset은 입력 거부다."""
    for bad in (10, -32):
        with pytest.raises(GuardError):
            compare.window(list(range(100)), bad, None, 32)

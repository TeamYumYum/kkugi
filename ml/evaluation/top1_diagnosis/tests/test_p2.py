from __future__ import annotations

import hashlib

import numpy as np
from PIL import Image

from evaluation.classifier_runtime import Preprocess
from evaluation.top1_diagnosis import p2
from evaluation.top1_diagnosis.tests.conftest import B8_CODES, bundle, rules, scores, spread


def _pre(mean: float, resize_short: int, center: int, margin: float) -> dict:
    return {"input_size": center, "resize_short": resize_short, "center_crop": center, "interpolation": "bicubic",
            "mean": [mean] * 3, "std": [0.25] * 3, "exif_transpose": True, "color": "RGB", "layout": "NCHW",
            "output": "logits", "training_crop": {"box_source": ["food"], "margin": margin}}


def _with_photos(tmp_path, b: dict) -> list[str]:
    """모든 대응 영역이 같은 합성 사진을 쓰게 하고, 영역 순서대로 정답 이름을 돌려준다."""
    path = tmp_path / "photo.png"
    tmp_path.mkdir(parents=True, exist_ok=True)
    Image.fromarray(np.random.default_rng(433).integers(0, 255, (64, 80, 3), dtype=np.uint8)).save(path)
    sha = hashlib.sha256(path.read_bytes()).hexdigest()
    names = []
    for f in b["foods"]:
        if f["roi"] is None:
            continue
        raw = ["10", "8", "60", "50"]
        b["rois"][f["roi"]] = {"roi_id": f["roi"], "image_path": str(path), "image_sha256": sha, "upright_size": [80, 64],
                               "raw_box": raw, "effective_box": p2.effective_box(raw, (80, 64), p2.S411_MARGIN)}
        names.append(f["name"])
    return names


class FakeModel:
    """입력 크기로 팔을 구분한다. 팔마다 앞에서 `ok[크기]`개 영역만 정답을 낸다."""

    def __init__(self, names: list[str], ok: dict[int, int]):
        self.names, self.ok, self.calls = names, ok, {}

    def __call__(self, x: np.ndarray) -> np.ndarray:
        size = x.shape[-1]
        i = self.calls.get(size, 0)
        self.calls[size] = i + 1
        name = self.names[i]
        code = name if i < self.ok[size] else next(c for c in B8_CODES if c != name)
        return np.array([scores(B8_CODES, [code])])


def test_identical_rules_share_arm(tmp_path):
    """D10: 크롭 항목이 같고 정규화만 다르면 한 번만 추론하고, 변화 0이라 전처리 요인 없음이다."""
    b = bundle(spread(9, 9, 18))
    names = _with_photos(tmp_path, b)
    model = FakeModel(names, {32: 9})
    result = p2.measure(b, rules(), _pre(0.4, 40, 32, 0.1), _pre(0.5, 40, 32, 0.1), model)
    assert result["rules_identical"] is True
    assert model.calls == {32: len(names)} and result["model_runs"] == len(names)
    assert result["own"] == result["alt"] == {"correct": 9, "total": 18, "precision": "INT8"}
    assert result["preprocessing_effect"] is False
    # 저장 벡터와 같은 Top1을 낸 영역은 재현으로 센다.
    assert result["reproduction_411"]["rois"] == len(names)


def test_effect_boundary(tmp_path):
    """D11: 크롭 규칙이 다르면 두 팔을 따로 추론한다. 차이는 두 방향 모두 본다. 5.0%p는 요인 있음, 4.88%p(2/41)와
    2.5%p는 없음이다. 규칙을 20(2.0%p)으로 바꾸면 2.5%p도 요인 있음이다."""
    loose = rules()
    loose["diagnosis"]["p2_change_permille"] = 20
    cases = [  # (자기 규칙 정답, 대체 규칙 정답, 분모, 규칙, 요인 있음)
        (20, 22, 40, rules(), True),
        (22, 20, 40, rules(), True),
        (20, 22, 41, rules(), False),
        (22, 20, 41, rules(), False),
        (20, 21, 40, rules(), False),
        (20, 21, 40, loose, True),
    ]
    for i, (own_ok, alt_ok, total, rule, expected) in enumerate(cases):
        b = bundle(spread(20, 20, total))
        names = _with_photos(tmp_path / str(i), b)
        model = FakeModel(names, {32: own_ok, 24: alt_ok})
        result = p2.measure(b, rule, _pre(0.4, 40, 32, 0.1), _pre(0.4, 30, 24, 0.2), model)
        assert result["rules_identical"] is False and model.calls == {32: total, 24: total}
        assert (result["own"]["correct"], result["alt"]["correct"]) == (own_ok, alt_ok)
        assert result["preprocessing_effect"] is expected, (own_ok, alt_ok, total)


def test_arm_preprocess_uses_own_normalization():
    """D12: 대체 규칙 팔의 크롭 항목은 그 규칙, mean·std는 모델 값이다."""
    pre = p2.arm_preprocess(_pre(0.4, 438, 384, 0.1), _pre(0.5, 400, 320, 0.2))
    assert isinstance(pre, Preprocess)
    assert (pre.resize_short, pre.center_crop, pre.input_size, pre.crop_margin) == (400, 320, 320, 0.2)
    assert pre.mean == (0.4, 0.4, 0.4) and pre.std == (0.25, 0.25, 0.25)


def test_effective_box_matches_411():
    """D13: 좌표를 먼저 반올림한 뒤 여백을 더한다(411 `eff`). 런타임 `crop_box`(반올림 없이 여백)와 다를 수 있다."""
    raw = ["10.4", "20.6", "110.5", "60.4"]
    assert p2.effective_box(raw, (200, 100), 0.1) == [0, 17, 120, 64]
    runtime = Preprocess.from_json(_pre(0.4, 40, 32, 0.1)).crop_box(tuple(float(v) for v in raw), (200, 100))
    assert runtime == (0, 17, 121, 64)
    assert p2.effective_box(["5", "5", "9", "60"], (200, 100), 0.1) == [0, 0, 200, 100]
    assert p2.effective_box(["150", "0", "200", "100"], (200, 100), 0.5) == [125, 0, 200, 100]

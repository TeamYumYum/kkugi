"""classifier_runtime: preprocess.json을 그대로 따르는 전처리와 모델 폴더 검증."""

from __future__ import annotations

import json
from pathlib import Path

import numpy as np
import pytest
from PIL import Image

from classifier_runtime import Classifier, ModelFolderError, Preprocess

PRE = {"input_size": 64, "resize_short": 73, "center_crop": 64, "interpolation": "bicubic",
       "mean": [0.5, 0.5, 0.5], "std": [0.5, 0.5, 0.5], "exif_transpose": False,
       "training_crop": {"box_source": ["food", "dish", "full"], "margin": 0.10}}


def test_preprocess_follows_json():
    pre = Preprocess.from_json(PRE)
    im = Image.new("RGB", (100, 80), (255, 0, 0))
    x = pre(im)
    assert x.shape == (1, 3, 64, 64) and x.dtype == np.float32
    assert x[0, 0].mean() == pytest.approx(1.0, abs=1e-5) and x[0, 1].mean() == pytest.approx(-1.0, abs=1e-5)  # (1-0.5)/0.5, (0-0.5)/0.5


def test_preprocess_matches_torchvision_resize_and_center_crop():
    """torchvision의 Resize(int)·CenterCrop과 픽셀 단위로 같아야 학습 평가와 서빙이 어긋나지 않는다."""
    torch = pytest.importorskip("torch")  # torch 없는 환경(CI verify-ml)에서는 건너뛴다
    T = pytest.importorskip("torchvision").transforms

    pre = Preprocess.from_json(PRE)
    rng = np.random.default_rng(0)
    for size in [(100, 80), (80, 100), (91, 73), (300, 301)]:
        im = Image.fromarray(rng.integers(0, 255, (size[1], size[0], 3), dtype=np.uint8))
        ref = T.Compose([T.Resize(73, interpolation=T.InterpolationMode.BICUBIC), T.CenterCrop(64), T.ToTensor(),
                         T.Normalize(PRE["mean"], PRE["std"])])(im).numpy()[None]
        assert np.allclose(pre(im), ref, atol=1e-5), size


def test_preprocess_box_crop_uses_margin_and_falls_back_on_degenerate_box():
    pre = Preprocess.from_json(PRE)
    assert pre.crop_box((100, 100, 300, 200), (1024, 768)) == (80, 90, 320, 210)
    assert pre.crop_box((100, 200, 300, 200), (640, 480)) == (0, 0, 640, 480)
    im = Image.new("RGB", (400, 300), (0, 0, 0))
    im.paste((255, 255, 255), (100, 100, 300, 200))  # 흰 상자 영역만 크롭하면 거의 흰색
    x = pre(im, (100, 100, 300, 200))
    assert x.mean() > 0.6


def make_constant_onnx(folder: Path, n_classes: int, favored: int, pre: dict = PRE, logit: float = 5.0) -> Path:
    """입력과 무관하게 `favored` 클래스의 로짓이 큰 상수 ONNX 모델과 짝 파일을 만든다(onnx 패키지만 사용)."""
    import onnx
    from onnx import TensorProto, helper, numpy_helper

    folder.mkdir(parents=True, exist_ok=True)
    size = pre["input_size"]
    logits = np.zeros((n_classes,), dtype=np.float32)
    logits[favored] = logit
    # ReduceMean(image) * 0 + bias → 배치 축을 유지하면서 상수 출력
    inp = helper.make_tensor_value_info("image", TensorProto.FLOAT, ["batch", 3, size, size])
    out = helper.make_tensor_value_info("logits", TensorProto.FLOAT, ["batch", n_classes])
    nodes = [
        helper.make_node("ReduceMean", ["image"], ["m"], axes=[1, 2, 3], keepdims=1),            # (b,1,1,1)
        helper.make_node("Reshape", ["m", "shape1"], ["m2"]),                                     # (b,1)
        helper.make_node("Mul", ["m2", "zero"], ["z"]),                                           # (b,1)*0
        helper.make_node("Add", ["z", "bias"], ["logits"]),                                       # (b,n)
    ]
    inits = [numpy_helper.from_array(np.array([-1, 1], dtype=np.int64), "shape1"),
             numpy_helper.from_array(np.array([0.0], dtype=np.float32), "zero"),
             numpy_helper.from_array(logits.reshape(1, n_classes), "bias")]
    graph = helper.make_graph(nodes, "const", [inp], [out], initializer=inits)
    model = helper.make_model(graph, opset_imports=[helper.make_opsetid("", 13)])
    model.ir_version = 8
    onnx.save(model, folder / "model.onnx")
    (folder / "preprocess.json").write_text(json.dumps(pre), encoding="utf-8")
    classes = [{"index": i, "code": f"0101100{i}", "name": f"음식{i}", "serving_g": 100 + i, "nutrition": {"kcal": 200.0 + i}}
               for i in range(n_classes)]
    (folder / "classes.json").write_text(json.dumps(classes, ensure_ascii=False), encoding="utf-8")
    return folder


def test_classifier_loads_folder_and_predicts(tmp_path: Path):
    clf = Classifier(make_constant_onnx(tmp_path / "m", 4, favored=2))
    proba = clf.predict_proba([Image.new("RGB", (90, 70)), Image.new("RGB", (120, 120))])
    assert proba.shape == (2, 4) and np.allclose(proba.sum(axis=1), 1.0)
    top = clf.topk(proba, 3)
    assert top[0][0][0].name == "음식2" and top[0][0][1] > 0.9 and len(top[1]) == 3


def test_classifier_rejects_incomplete_folder(tmp_path: Path):
    (tmp_path / "m").mkdir()
    with pytest.raises(ModelFolderError):
        Classifier(tmp_path / "m")

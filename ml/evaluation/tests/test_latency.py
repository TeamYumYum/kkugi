"""latency.py 테스트. 작은 MatMul ONNX 모델로 양자화와 측정을 돈다."""

from __future__ import annotations

import json
from pathlib import Path

import numpy as np

import latency


def _make_matmul_model(folder: Path, size: int = 8, n_classes: int = 4) -> Path:
    import onnx
    from onnx import TensorProto, helper, numpy_helper

    folder.mkdir(parents=True)
    w = numpy_helper.from_array(np.random.default_rng(0).standard_normal((3 * size * size, n_classes)).astype(np.float32), "w")
    shape = numpy_helper.from_array(np.array([1, 3 * size * size], dtype=np.int64), "shape")
    graph = helper.make_graph(
        [helper.make_node("Reshape", ["image", "shape"], ["flat"]), helper.make_node("MatMul", ["flat", "w"], ["logits"])],
        "tiny", [helper.make_tensor_value_info("image", TensorProto.FLOAT, [1, 3, size, size])],
        [helper.make_tensor_value_info("logits", TensorProto.FLOAT, [1, n_classes])], initializer=[w, shape])
    model = helper.make_model(graph, opset_imports=[helper.make_opsetid("", 13)])
    model.ir_version = 8  # onnx 패키지 기본 IR 버전이 onnxruntime 지원 범위보다 높다
    onnx.save(model, folder / "model.onnx")
    (folder / "classes.json").write_text(json.dumps([{"index": i, "code": f"c{i}", "name": f"n{i}"} for i in range(n_classes)]))
    (folder / "preprocess.json").write_text(json.dumps({"input_size": size}))
    return folder


def test_latency_reports_fp32_and_int8(tmp_path: Path):
    fp32 = _make_matmul_model(tmp_path / "run")
    assert latency.main(["quantize", "--model", str(fp32), "--out", str(fp32 / "int8")]) == 0
    assert (fp32 / "int8" / "model.onnx").exists() and (fp32 / "int8" / "classes.json").exists()
    out = tmp_path / "latency.json"
    assert latency.main(["measure", "--model", str(fp32), "--model", str(fp32 / "int8"), "--threads", "2", "--runs", "5",
                         "--warmup", "1", "--out", str(out)]) == 0
    report = json.loads(out.read_text(encoding="utf-8"))
    assert report["cpu"] and len(report["results"]) == 2
    for r in report["results"]:
        assert r["threads"] == 2 and r["runs"] == 5 and r["input_size"] == 8
        assert 0 < r["p50_sec"] <= r["p95_sec"] and r["within_budget"] is True


def test_quantize_keeps_conv_in_float(tmp_path: Path):
    import onnx
    from onnx import TensorProto, helper, numpy_helper

    folder = tmp_path / "run"
    folder.mkdir()
    rng = np.random.default_rng(0)
    nodes = [helper.make_node("Conv", ["image", "k"], ["c"], group=3, kernel_shape=[3, 3], pads=[1, 1, 1, 1]),
             helper.make_node("Reshape", ["c", "shape"], ["flat"]), helper.make_node("MatMul", ["flat", "w"], ["logits"])]
    inits = [numpy_helper.from_array(rng.standard_normal((3, 1, 3, 3)).astype(np.float32), "k"),
             numpy_helper.from_array(np.array([1, 3 * 8 * 8], dtype=np.int64), "shape"),
             numpy_helper.from_array(rng.standard_normal((3 * 8 * 8, 4)).astype(np.float32), "w")]
    graph = helper.make_graph(nodes, "conv", [helper.make_tensor_value_info("image", TensorProto.FLOAT, [1, 3, 8, 8])],
                              [helper.make_tensor_value_info("logits", TensorProto.FLOAT, [1, 4])], initializer=inits)
    model = helper.make_model(graph, opset_imports=[helper.make_opsetid("", 13)])
    model.ir_version = 8
    onnx.save(model, folder / "model.onnx")
    (folder / "classes.json").write_text(json.dumps([{"index": i, "code": f"c{i}", "name": f"n{i}"} for i in range(4)]))
    (folder / "preprocess.json").write_text(json.dumps({"input_size": 8}))

    latency.quantize(folder, folder / "int8")
    ops = {n.op_type for n in onnx.load(folder / "int8" / "model.onnx").graph.node}
    assert "MatMulInteger" in ops and "Conv" in ops and "ConvInteger" not in ops


def test_latency_gate_flags_over_budget(tmp_path: Path):
    r = latency.measure(_make_matmul_model(tmp_path / "run"), threads=1, runs=3, warmup=0, budget=1e-9)
    assert r["within_budget"] is False and r["budget_sec"] == 1e-9

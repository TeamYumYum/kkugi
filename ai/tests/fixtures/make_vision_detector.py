"""tests/fixtures/vision_detector/model.onnx를 만든다. 입력과 무관하게 같은 상자 9개를 내는 상수 모델이다.

실행: `python ai/tests/fixtures/make_vision_detector.py` (onnx 패키지 필요. 서빙과 테스트에는 필요 없다)
상자는 3×3 격자의 겹치지 않는 칸(너비·높이 0.2)이고 점수는 SCORES 순서다.
"""

from pathlib import Path

import numpy as np
import onnx
from onnx import TensorProto, helper, numpy_helper

SCORES = [0.88, 0.73, 0.50, 0.45, 0.40, 0.38, 0.35, 0.20, 0.15]
CENTERS = [(x, y) for y in (0.2, 0.5, 0.8) for x in (0.2, 0.5, 0.8)]


def main() -> None:
    logit = np.log(np.array(SCORES) / (1 - np.array(SCORES)))
    logits = np.stack([logit, logit - 3.0], axis=1)[None].astype(np.float32)  # 질의 2개. 첫 질의가 늘 높다
    boxes = np.array([[cx, cy, 0.2, 0.2] for cx, cy in CENTERS], dtype=np.float32)[None]
    graph = helper.make_graph(
        [
            helper.make_node("Constant", [], ["logits"], value=numpy_helper.from_array(logits)),
            helper.make_node("Constant", [], ["pred_boxes"], value=numpy_helper.from_array(boxes)),
        ],
        "constant-detector",
        [helper.make_tensor_value_info("pixel_values", TensorProto.FLOAT, [1, 3, 64, 64])],
        [
            helper.make_tensor_value_info("logits", TensorProto.FLOAT, [1, 9, 2]),
            helper.make_tensor_value_info("pred_boxes", TensorProto.FLOAT, [1, 9, 4]),
        ],
    )
    model = helper.make_model(graph, opset_imports=[helper.make_opsetid("", 17)])
    model.ir_version = 9
    out = Path(__file__).parent / "vision_detector"
    out.mkdir(exist_ok=True)
    onnx.save(model, out / "model.onnx")


if __name__ == "__main__":
    main()

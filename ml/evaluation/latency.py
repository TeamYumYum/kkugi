"""분류기 ONNX의 CPU 1장 추론 지연을 잰다(S15P31E101-235).

서빙은 앱 서버(GPU 없음)의 onnxruntime CPU다. 지연 기준은 사진 한 장 모델 추론 p95 1초 이하다(2026-10-23 확정).
양자화와 측정을 나눈 이유: 측정은 앱 서버에서 하는데, 거기에는 `onnx` 패키지 없이 onnxruntime만 있을 수 있다.

    # 학습 환경에서 동적 int8 모델 폴더를 만든다(model.onnx + classes.json + preprocess.json, eval_classifier.py로 정확도 평가 가능)
    python ml/evaluation/latency.py quantize --model <run 폴더> --out <run 폴더>/int8

    # 측정 환경(앱 서버)에서 잰다. numpy와 onnxruntime만 쓴다
    python ml/evaluation/latency.py measure --model <run 폴더> --model <run 폴더>/int8 --threads 2 --out latency.json

입력은 `preprocess.json`의 크기를 가진 난수 텐서다. 전처리(디코딩·리사이즈) 시간은 넣지 않는다.
"""

from __future__ import annotations

import argparse
import json
import math
import platform
import shutil
import sys
import time
from pathlib import Path

PAIR_FILES = ("classes.json", "preprocess.json")
DEFAULT_BUDGET_SEC = 1.0


def quantize(model_dir: Path, out_dir: Path) -> Path:
    """MatMul 가중치만 int8로 바꾼 모델 폴더를 만든다. 짝 파일은 그대로 복사한다.

    `op_types_to_quantize`를 비우면 onnxruntime 기본 목록에 든 Conv까지 ConvInteger로 바뀐다. ConvNeXt의 depthwise Conv를
    ConvInteger로 바꾸면 CPU에서 fp32보다 느려지므로 pointwise 층(MatMul)만 바꾼다.
    """
    from onnxruntime.quantization import QuantType, quantize_dynamic

    out_dir.mkdir(parents=True, exist_ok=True)
    quantize_dynamic(str(model_dir / "model.onnx"), str(out_dir / "model.onnx"), op_types_to_quantize=["MatMul"],
                     weight_type=QuantType.QInt8)
    for name in PAIR_FILES:
        shutil.copyfile(model_dir / name, out_dir / name)
    return out_dir


def _percentile(sorted_vals: list[float], q: float) -> float:
    """가장 가까운 순위(nearest-rank) 백분위수. 반복 수가 적어도 실제 측정값 중 하나를 돌려준다."""
    k = max(0, min(len(sorted_vals) - 1, math.ceil(q * len(sorted_vals)) - 1))
    return sorted_vals[k]


def measure(model_dir: Path, threads: int, runs: int, warmup: int, budget: float) -> dict:
    import numpy as np
    import onnxruntime as ort

    size = int(json.loads((model_dir / "preprocess.json").read_text(encoding="utf-8"))["input_size"])
    opts = ort.SessionOptions()
    opts.intra_op_num_threads = threads
    opts.inter_op_num_threads = 1
    sess = ort.InferenceSession(str(model_dir / "model.onnx"), opts, providers=["CPUExecutionProvider"])
    name = sess.get_inputs()[0].name
    x = np.random.default_rng(0).standard_normal((1, 3, size, size), dtype=np.float32)
    for _ in range(warmup):
        sess.run(None, {name: x})
    times = []
    for _ in range(runs):
        t0 = time.perf_counter()
        sess.run(None, {name: x})
        times.append(time.perf_counter() - t0)
    times.sort()
    p95 = _percentile(times, 0.95)
    return {"model": str(model_dir), "model_mb": round((model_dir / "model.onnx").stat().st_size / 2**20, 1), "input_size": size,
            "threads": threads, "runs": runs, "warmup": warmup, "p50_sec": round(_percentile(times, 0.50), 6),
            "p95_sec": round(p95, 6), "mean_sec": round(sum(times) / len(times), 6), "budget_sec": budget, "within_budget": p95 <= budget}


def _cpu_name() -> str:
    try:
        for line in Path("/proc/cpuinfo").read_text().splitlines():
            if line.startswith("model name"):
                return line.split(":", 1)[1].strip()
    except OSError:
        pass
    return platform.processor() or platform.machine()


def main(argv: list[str] | None = None) -> int:
    p = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    sub = p.add_subparsers(dest="cmd", required=True)
    q = sub.add_parser("quantize", help="동적 int8 모델 폴더 만들기")
    q.add_argument("--model", required=True, type=Path)
    q.add_argument("--out", required=True, type=Path)
    m = sub.add_parser("measure", help="CPU 1장 추론 지연 측정")
    m.add_argument("--model", required=True, type=Path, action="append", help="모델 폴더. 여러 번 줄 수 있다")
    m.add_argument("--threads", type=int, default=2, help="onnxruntime intra-op 스레드 수(앱 서버 vCPU 수)")
    m.add_argument("--runs", type=int, default=50)
    m.add_argument("--warmup", type=int, default=5)
    m.add_argument("--budget", type=float, default=DEFAULT_BUDGET_SEC, help="p95 예산(초)")
    m.add_argument("--out", required=True, type=Path, help="결과 JSON 경로")
    a = p.parse_args(argv)

    if a.cmd == "quantize":
        print(f"int8 모델 폴더: {quantize(a.model, a.out)}")
        return 0
    results = [measure(d, a.threads, a.runs, a.warmup, a.budget) for d in a.model]
    report = {"cpu": _cpu_name(), "results": results}
    a.out.parent.mkdir(parents=True, exist_ok=True)
    a.out.write_text(json.dumps(report, ensure_ascii=False, indent=1), encoding="utf-8")
    for r in results:
        print(f"{r['model']}: p50 {r['p50_sec']}s p95 {r['p95_sec']}s ({'통과' if r['within_budget'] else '초과'}, 예산 {r['budget_sec']}s)")
    return 0


if __name__ == "__main__":
    sys.exit(main())

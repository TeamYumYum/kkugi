"""v2 val 평가: 정답 크롭·탐지 크롭 Top1·Top5와 기존396 Top1(S15P31E101-434 플랜 2.6).

    python -m training.w09a.eval_v2val --dataset <변환기 출력> --labels-sha S --image-root <union 폴더> \\
        --crop-source <crop_source.jsonl> --crop-source-sha S --model-dir <모델 폴더> \\
        --pin model.onnx=S --pin classes.json=S --pin preprocess.json=S --precision FP|INT8 \\
        --existing-classes <v3 classes.json> --existing-classes-sha S --out <결과.json> --ledger L --run-id R

입력은 변환기 출력의 val 행뿐이다. 변환기 출력에는 test 행이 없고, 이 도구도 train·val이 아닌 행이 있으면 코드 2로 거부한다.
열어 본 사진은 val 행의 사진뿐이며 그 수와 목록 SHA를 결과에 남긴다. 탐지 크롭 지표의 분모는 대응 상자가 있는 val 사진이다
(Q-434-5 A). 대응률은 함께 낸다. FP는 onnxruntime(`--backend onnx`) 또는 torch 체크포인트(`--backend torch`, GPU0)로 잰다.
"""

from __future__ import annotations

import argparse
import csv
import hashlib
import json
import sys
from collections.abc import Callable
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

import numpy as np
from PIL import Image

from guard.exit_codes import INPUT_REJECTED, GuardError

from . import common

MODEL_FILES = ("model.onnx", "classes.json", "preprocess.json")
PRECISIONS = ("FP", "INT8")
INT8_OPS = frozenset({"MatMulInteger", "DynamicQuantizeLinear"})  # B8과 같은 MatMul 동적 int8 그래프의 표시


def check_precision(model_path: Path, precision: str) -> list[str]:
    """그래프로 정밀도 표시를 확인한다(434 리뷰 F7). INT8이면 동적 int8 연산이 모두 있고, FP면 하나도 없어야 한다."""
    import onnx

    ops = sorted({n.op_type for n in onnx.load(str(model_path), load_external_data=False).graph.node} & INT8_OPS)
    if (precision == "INT8" and set(ops) != INT8_OPS) or (precision == "FP" and ops):
        raise GuardError(INPUT_REJECTED, f"--precision {precision}가 그래프와 맞지 않는다(동적 int8 연산 {ops})")
    return ops


def merges() -> dict[str, str]:
    with open(common.ML / "datasets" / "aihub74_merges.csv", encoding="utf-8", newline="") as f:
        return {r["code"]: r["into"] for r in csv.DictReader(f)}


def box(lab: dict, prefix: str) -> tuple[int, int, int, int] | None:
    vals = [lab.get(f"{prefix}_{k}", "") for k in ("xmin", "ymin", "xmax", "ymax")]
    return tuple(int(v) for v in vals) if all(v != "" for v in vals) else None  # type: ignore[return-value]


def val_rows(dataset: Path, crop_source: Path) -> list[dict]:
    """val 행과 대응 탐지 상자. 정답 상자는 학습과 같다(food, 없으면 dish, 없으면 전체)."""
    rows = []
    with open(dataset / "labels.csv", encoding="utf-8", newline="") as f:
        for lab in csv.DictReader(f):
            if lab["split"] not in ("train", "val"):
                raise GuardError(INPUT_REJECTED, f"평가 입력에 train·val이 아닌 행이 있다: {lab['split']} {lab['stem']}")
            if lab["split"] == "val":
                rows.append({"source": lab["source"], "stem": lab["stem"], "code": lab["code"], "work_path": lab["work_path"],
                             "gt_box": box(lab, "food") or box(lab, "dish"), "det_box": None})
    by_path = {r["work_path"]: r for r in rows}
    with open(crop_source, encoding="utf-8") as f:
        for line in f:
            if not line.strip():
                continue
            c = json.loads(line)
            if c["split"] != "val":
                continue
            r = by_path.get(c["work_path"])
            if r is None or r["code"] != c["code"]:
                raise GuardError(INPUT_REJECTED, f"크롭 원천 val 행이 평가 행과 맞지 않는다: {c['work_path']}")
            r["det_box"] = tuple(c["det_box"])
    if not rows:
        raise GuardError(INPUT_REJECTED, "val 행이 없다")
    return sorted(rows, key=lambda r: (r["source"], r["stem"]))


def topk_hits(logits: np.ndarray, truth: list[int], k: int) -> tuple[int, int]:
    """(Top1 맞힌 수, Topk 맞힌 수). 동점은 낮은 색인이 앞선다."""
    order = np.argsort(-logits, axis=1, kind="stable")[:, :k]
    t = np.asarray(truth)[:, None]
    return int((order[:, 0] == t[:, 0]).sum()), int((order == t).any(axis=1).sum())


class Opener:
    """val 사진만 연다. 열어 본 경로를 모은다."""

    def __init__(self, image_root: Path, allowed: set[str]):
        self.root, self.allowed, self.opened = image_root, allowed, set()

    def __call__(self, work_path: str) -> Image.Image:
        if work_path not in self.allowed:
            raise GuardError(INPUT_REJECTED, f"val이 아닌 사진을 열려 했다: {work_path}")
        self.opened.add(work_path)
        return Image.open(self.root / work_path)


def run_logits(rows: list[dict], key: str, preprocess, logits_fn: Callable[[np.ndarray], np.ndarray], opener: Opener,
               batch_size: int, workers: int) -> np.ndarray:
    def prep(r: dict) -> np.ndarray:
        with opener(r["work_path"]) as im:
            return preprocess(im, r[key])

    out = []
    with ThreadPoolExecutor(workers) as ex:
        for i in range(0, len(rows), batch_size):
            x = np.concatenate(list(ex.map(prep, rows[i:i + batch_size])), axis=0)
            out.append(np.asarray(logits_fn(x), dtype=np.float32))
    return np.concatenate(out, axis=0) if out else np.zeros((0, 0), dtype=np.float32)


def ort_session(model_path: Path, threads: int):
    """CPU onnxruntime 세션. 스레드 수를 정하지 않으면 물리 코어 수만큼 쓰므로 늘 명시한다(434 CPU 재발 방지 C1).

    onnxruntime의 스레드 풀은 `OMP_NUM_THREADS`를 따르지 않는다. 그래서 환경 변수가 아니라 세션 옵션으로 막는다.
    """
    import onnxruntime as ort

    opts = ort.SessionOptions()
    opts.intra_op_num_threads, opts.inter_op_num_threads = threads, 1
    return ort.InferenceSession(str(model_path), sess_options=opts, providers=["CPUExecutionProvider"])


def onnx_logits(model_path: Path, threads: int = 8) -> Callable[[np.ndarray], np.ndarray]:
    sess = ort_session(model_path, threads)
    name = sess.get_inputs()[0].name
    return lambda x: sess.run(None, {name: x})[0]


def torch_logits(model_name: str, checkpoint: Path, n_classes: int, device: str,
                 threads: int = 8) -> Callable[[np.ndarray], np.ndarray]:
    import timm
    import torch

    torch.set_num_threads(threads)  # GPU에서 돌아도 CPU 연산 스레드는 코어 수가 기본이다
    model = timm.create_model(model_name, pretrained=False, num_classes=n_classes)
    model.load_state_dict(torch.load(checkpoint, map_location="cpu", weights_only=True))
    model = model.to(device).eval()

    def fn(x: np.ndarray) -> np.ndarray:
        with torch.no_grad():
            return model(torch.from_numpy(x).to(device)).float().cpu().numpy()
    return fn


def evaluate(rows: list[dict], codes: list[str], existing: set[str], preprocess, logits_fn, opener: Opener,
             batch_size: int = 32, workers: int = 8) -> dict:
    pos = {c: i for i, c in enumerate(codes)}
    missing = sorted({r["code"] for r in rows} - set(pos))
    if missing:
        raise GuardError(INPUT_REJECTED, f"모델 클래스에 없는 val 코드: {missing[:5]}")
    gt = run_logits(rows, "gt_box", preprocess, logits_fn, opener, batch_size, workers)
    g1, g5 = topk_hits(gt, [pos[r["code"]] for r in rows], 5)
    ex_idx = [i for i, r in enumerate(rows) if r["code"] in existing]
    e1 = topk_hits(gt[ex_idx], [pos[rows[i]["code"]] for i in ex_idx], 1)[0] if ex_idx else 0
    det_rows = [r for r in rows if r["det_box"] is not None]
    d1 = d5 = 0
    if det_rows:
        det = run_logits(det_rows, "det_box", preprocess, logits_fn, opener, batch_size, workers)
        d1, d5 = topk_hits(det, [pos[r["code"]] for r in det_rows], 5)
    n, nd = len(rows), len(det_rows)
    return {"gt_top1": {"correct": g1, "n": n}, "gt_top5": {"correct": g5, "n": n},
            "det_top1": {"correct": d1, "n": nd}, "det_top5": {"correct": d5, "n": nd},
            "existing396_top1": {"correct": e1, "n": len(ex_idx)}, "det_match": {"matched": nd, "n": n}}


def check_cpu(workers: int, ort_threads: int, budget: int) -> None:
    """전처리 스레드와 연산 스레드가 각 1 이상이고 합계가 CPU 예산 이하인지 본다. 아니면 코드 2(C2).

    예산은 `common.CPU_BUDGET`(48)을 넘을 수 없다. 넘는 예산을 받으면 인자 하나로 상한을 우회하게 된다(434 CPU 리뷰 H1).
    """
    if budget > common.CPU_BUDGET:
        raise GuardError(INPUT_REJECTED, f"--cpu-budget {budget}이 공유 서버 상한 {common.CPU_BUDGET}을 넘는다")
    if workers < 1 or ort_threads < 1 or budget < 1 or workers + ort_threads > budget:
        raise GuardError(INPUT_REJECTED, f"CPU 스레드 workers {workers} + ort-threads {ort_threads}가 예산 {budget}을 넘거나 0 이하다")


def main(argv: list[str] | None = None) -> dict:
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("--dataset", required=True)
    parser.add_argument("--labels-sha", required=True)
    parser.add_argument("--image-root", required=True)
    parser.add_argument("--crop-source", required=True)
    parser.add_argument("--crop-source-sha", required=True)
    parser.add_argument("--model-dir", required=True)
    parser.add_argument("--pin", action="append", default=[], help="모델 폴더 파일=SHA256. 세 파일 모두")
    parser.add_argument("--precision", required=True, choices=PRECISIONS)
    parser.add_argument("--backend", choices=("onnx", "torch"), default="onnx")
    parser.add_argument("--torch-model")
    parser.add_argument("--checkpoint")
    parser.add_argument("--checkpoint-sha")
    parser.add_argument("--device", default="cuda")
    parser.add_argument("--existing-classes", required=True, help="v3 classes.json(기존396)")
    parser.add_argument("--existing-classes-sha", required=True)
    parser.add_argument("--train-result", help="학습 result.json. 중단 기록(stopped)과 시작 가중치 val을 옮겨 적는다")
    parser.add_argument("--name", required=True, help="팔 이름(A0, A1-1:1 등)")
    parser.add_argument("--stage", required=True, help="원장 단계 이름(예: S4-eval, S8-eval)")
    parser.add_argument("--batch-size", type=int, default=32)
    parser.add_argument("--workers", type=int, default=8, help="전처리 스레드 수")
    parser.add_argument("--ort-threads", type=int, default=8, help="onnxruntime·torch 연산 스레드 수")
    parser.add_argument("--cpu-budget", type=int, default=common.CPU_BUDGET,
                        help="전처리와 연산 스레드 합계 상한. 공유 서버의 우리 몫(48) 이하만 받는다")
    parser.add_argument("--out", required=True)
    common.add_common_args(parser)
    args = parser.parse_args(argv)
    pins = dict(p.split("=", 1) for p in args.pin)
    if sorted(pins) != sorted(MODEL_FILES):
        raise GuardError(INPUT_REJECTED, f"모델 핀은 {MODEL_FILES} 세 파일이어야 한다: {sorted(pins)}")
    if args.backend == "torch" and not (args.torch_model and args.checkpoint and args.checkpoint_sha):
        raise GuardError(INPUT_REJECTED, "torch 백엔드에는 --torch-model, --checkpoint, --checkpoint-sha가 필요하다")
    if args.backend == "torch" and args.precision != "FP":
        raise GuardError(INPUT_REJECTED, "torch 백엔드는 FP만 잰다")
    check_cpu(args.workers, args.ort_threads, args.cpu_budget)
    model_dir, dataset, image_root = Path(args.model_dir), Path(args.dataset), Path(args.image_root)

    def compute(rules: dict):
        from evaluation.classifier_runtime import Preprocess

        inputs = {"labels_csv": common.pin(dataset / "labels.csv", args.labels_sha, "변환기 labels.csv"),
                  "crop_source": common.pin(args.crop_source, args.crop_source_sha, "크롭 원천"),
                  "existing_classes": common.pin(args.existing_classes, args.existing_classes_sha, "v3 classes.json"),
                  "model": {f: common.pin(model_dir / f, pins[f], f) for f in MODEL_FILES}}
        check_precision(model_dir / "model.onnx", args.precision)
        if args.backend == "torch":
            inputs["checkpoint"] = common.pin(args.checkpoint, args.checkpoint_sha, "체크포인트")
        train_result = None
        if args.train_result:
            inputs["train_result"] = common.pin(args.train_result, None, "학습 result.json")
            train_result = json.loads(Path(args.train_result).read_text(encoding="utf-8"))
        rows = val_rows(dataset, Path(args.crop_source))
        classes = sorted(json.loads((model_dir / "classes.json").read_text(encoding="utf-8")), key=lambda c: c["index"])
        codes = [c["code"] for c in classes]
        mg = merges()
        existing = {mg.get(c["code"], c["code"]) for c in json.loads(Path(args.existing_classes).read_text(encoding="utf-8"))}
        preprocess = Preprocess.from_json(json.loads((model_dir / "preprocess.json").read_text(encoding="utf-8")))
        fn = (onnx_logits(model_dir / "model.onnx", args.ort_threads) if args.backend == "onnx"
              else torch_logits(args.torch_model, Path(args.checkpoint), len(codes), args.device, args.ort_threads))
        opener = Opener(image_root, {r["work_path"] for r in rows})
        metrics = evaluate(rows, codes, existing, preprocess, fn, opener, args.batch_size, args.workers)
        opened = sorted(opener.opened)
        doc = {"inputs": inputs, "name": args.name, "precision": args.precision, "backend": args.backend,
               "cpu": {"workers": args.workers, "ort_threads": args.ort_threads, "budget": args.cpu_budget},
               "metrics": metrics, "photos_opened": len(opened),
               "photos_opened_sha256": hashlib.sha256("\n".join(opened).encode("utf-8")).hexdigest(),
               "train_stopped": (train_result or {}).get("stopped"), "train_a0_val": (train_result or {}).get("a0_val")}
        return doc, []

    doc = common.run(args, args.stage, [args.out], [args.dataset, args.image_root, args.crop_source, args.model_dir,
                                                   args.existing_classes, args.checkpoint, args.train_result], compute)
    print({k: v for k, v in doc["metrics"].items()})
    return doc


if __name__ == "__main__":
    sys.exit(common.cli(main))

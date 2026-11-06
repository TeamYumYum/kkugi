"""S8 재양자화와 후보 묶음(S15P31E101-434 플랜 2.7, 427 T14).

    # 1) FP 모델 폴더 → MatMul 동적 int8 폴더(B8과 같은 방식). 같은 난수 입력의 Top1 일치율과 최대 logit 오차를 남긴다
    python -m training.w09a.requant quantize --fp-dir <FP 폴더> --pin model.onnx=S --pin classes.json=S \\
        --pin preprocess.json=S --out-dir <새 int8 폴더> --ledger L --run-id R

    # 2) v2 val 정답 크롭 Top1의 FP·INT8 차이(양방향)를 규칙 `stops.S8.int8_fp_top1_gap_permille`로 본다. 넘으면 종료 코드 1
    python -m training.w09a.requant check --fp-eval <FP 평가> --int8-eval <INT8 평가> --requant <requant.json> \\
        --file fp/model.onnx=<경로> ... --out <candidate_manifest.json> --ledger L --run-id R

`check`가 통과하면 결과가 후보 묶음 manifest다. `--file`로 준 파일마다 SHA를 적는다.
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

import numpy as np

from guard import judge
from guard import rules as rules_mod
from guard.exit_codes import INPUT_PIN_MISMATCH, INPUT_REJECTED, GuardError

from . import common
from .eval_v2val import MODEL_FILES, onnx_logits

AGREEMENT_INPUTS = 16
AGREEMENT_SEED = 0
AGREEMENT_THREADS = 8  # 난수 16장이라 적은 스레드로 충분하다(434 CPU 재발 방지)


def agreement(fp_model: Path, int8_model: Path, input_size: int, n: int = AGREEMENT_INPUTS) -> dict:
    """같은 난수 입력에서 두 모델의 Top1 일치 수와 최대 logit 절대 오차.

    입력은 표준정규 난수 텐서다(val 크롭이 아니다). val 기준 차이는 `check`가 평가 결과로 따로 본다(434 리뷰 F6).
    """
    x = np.random.default_rng(AGREEMENT_SEED).standard_normal((n, 3, input_size, input_size)).astype(np.float32)
    a, b = onnx_logits(fp_model, AGREEMENT_THREADS)(x), onnx_logits(int8_model, AGREEMENT_THREADS)(x)
    return {"inputs": n, "seed": AGREEMENT_SEED, "input_kind": "standard_normal", "top1_agree": int((a.argmax(1) == b.argmax(1)).sum()),
            "max_abs_logit_diff": float(np.abs(a - b).max())}


def gap_check(fp_eval: dict, int8_eval: dict, rules: dict) -> dict:
    if fp_eval["precision"] != "FP" or int8_eval["precision"] != "INT8":
        raise GuardError(INPUT_REJECTED, f"FP와 INT8 평가가 필요하다: {fp_eval['precision']}, {int8_eval['precision']}")
    for key in ("labels_csv", "crop_source"):
        if fp_eval["inputs"][key] != int8_eval["inputs"][key]:
            raise GuardError(INPUT_REJECTED, f"두 평가의 입력 {key}가 다르다")
    fp, q = fp_eval["metrics"]["gt_top1"], int8_eval["metrics"]["gt_top1"]
    if fp["n"] != q["n"]:
        raise GuardError(INPUT_REJECTED, f"두 평가의 분모가 다르다: {fp['n']} ≠ {q['n']}")
    permille = int(rules_mod.require(rules, "stops", "S8", "int8_fp_top1_gap_permille"))
    a, b = judge.Rate(fp["correct"], fp["n"]), judge.Rate(q["correct"], q["n"])
    # 427 G2-S8의 "INT8−FP Top1 차이"는 크기로 읽는다. INT8이 크게 높아도 같은 모델이 아니라는 신호다(434 리뷰 F6)
    over = judge.diff_gt(a, b, permille) or judge.diff_gt(b, a, permille)
    return {"fp_gt_top1": fp, "int8_gt_top1": q, "gap_permille_limit": permille, "direction": "both", "over_limit": over}


def check_link(requant_doc: dict, fp_eval: dict, int8_eval: dict, files: dict[str, str]) -> None:
    """평가한 두 모델이 `requant quantize`의 입력·출력이고, 묶음 파일도 같은 모델인지 본다. 다르면 코드 4(434 리뷰 F6)."""
    pairs = {"FP 평가 모델": (fp_eval["inputs"]["model"]["model.onnx"], requant_doc["inputs"]["model.onnx"]),
             "INT8 평가 모델": (int8_eval["inputs"]["model"]["model.onnx"], requant_doc["int8"]["model.onnx"]),
             "묶음 fp/model.onnx": (files.get("fp/model.onnx"), requant_doc["inputs"]["model.onnx"]),
             "묶음 int8/model.onnx": (files.get("int8/model.onnx"), requant_doc["int8"]["model.onnx"])}
    wrong = [k for k, (x, y) in pairs.items() if x != y]
    if wrong:
        raise GuardError(INPUT_PIN_MISMATCH, f"양자화 기록과 SHA가 다르다: {wrong}")


def main(argv: list[str] | None = None) -> dict:
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    sub = parser.add_subparsers(dest="cmd", required=True)
    q = sub.add_parser("quantize")
    q.add_argument("--fp-dir", required=True)
    q.add_argument("--pin", action="append", default=[])
    q.add_argument("--out-dir", required=True)
    common.add_common_args(q)
    c = sub.add_parser("check")
    c.add_argument("--fp-eval", required=True)
    c.add_argument("--int8-eval", required=True)
    c.add_argument("--requant", required=True, help="requant quantize의 결과 requant.json")
    c.add_argument("--file", action="append", default=[], help="묶음 이름=경로")
    c.add_argument("--out", required=True)
    common.add_common_args(c)
    args = parser.parse_args(argv)

    if args.cmd == "quantize":
        pins = dict(p.split("=", 1) for p in args.pin)
        if sorted(pins) != sorted(MODEL_FILES):
            raise GuardError(INPUT_REJECTED, f"FP 핀은 {MODEL_FILES} 세 파일이어야 한다: {sorted(pins)}")
        fp_dir, out_dir = Path(args.fp_dir), Path(args.out_dir)
        if out_dir.exists():
            raise GuardError(INPUT_REJECTED, f"출력 폴더가 이미 있다: {out_dir}")

        def compute(rules: dict):
            from evaluation.latency import quantize

            inputs = {f: common.pin(fp_dir / f, pins[f], f) for f in MODEL_FILES}
            quantize(fp_dir, out_dir)
            size = int(json.loads((fp_dir / "preprocess.json").read_text(encoding="utf-8"))["input_size"])
            return {"inputs": inputs, "int8": {f: common.pin(out_dir / f, None, f) for f in MODEL_FILES},
                    "agreement": agreement(fp_dir / "model.onnx", out_dir / "model.onnx", size)}, []

        doc = common.run(args, "S8-quantize", [out_dir / "requant.json"], [args.fp_dir], compute)
        print(doc["agreement"])
        return doc

    files = [tuple(x.split("=", 1)) for x in args.file]
    if any(len(f) != 2 for f in files) or len({n for n, _ in files}) != len(files):
        raise GuardError(INPUT_REJECTED, f"--file은 서로 다른 이름=경로다: {args.file}")

    def compute(rules: dict):
        fp_sha, q_sha = common.pin(args.fp_eval, None, "FP 평가"), common.pin(args.int8_eval, None, "INT8 평가")
        fp_eval = json.loads(Path(args.fp_eval).read_text(encoding="utf-8"))
        int8_eval = json.loads(Path(args.int8_eval).read_text(encoding="utf-8"))
        rq_sha = common.pin(args.requant, None, "requant.json")
        file_shas = {n: common.pin(p, None, n) for n, p in files}
        check_link(json.loads(Path(args.requant).read_text(encoding="utf-8")), fp_eval, int8_eval, file_shas)
        gap = gap_check(fp_eval, int8_eval, rules)
        doc = {"inputs": {"fp_eval": fp_sha, "int8_eval": q_sha, "requant": rq_sha}, "gap": gap, "files": file_shas}
        if gap["over_limit"]:
            raise common.Stop(f"v2 val 정답 크롭 Top1의 FP−INT8 차이가 양방향으로 {gap['gap_permille_limit']}‰를 넘는다", doc)
        return doc, []

    doc = common.run(args, "S8-check", [args.out], [args.fp_eval, args.int8_eval, args.requant, *[p for _, p in files]],
                     compute)
    print(doc["gap"])
    return doc


if __name__ == "__main__":
    sys.exit(common.cli(main))

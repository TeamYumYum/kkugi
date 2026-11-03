"""P3 도메인 진단과 P1×P3 최종 판정(S15P31E101-433 플랜 8.1, 427 플랜 2.4·T28).

분할 v2 깨끗한 공통 test의 진단 절반에서 v3·B8 FP·B8 INT8의 기존396 Top1을 잰다. 게이트 절반은 열지 않는다.
상자는 labels.csv의 라벨 상자이고 크롭은 모델 `preprocess.json`의 학습 규칙이다(`eval_classifier split`과 같다).
B8의 Top1은 1,017코드 전체에서 고른다. 396코드로 제한한 값은 참고로만 낸다.
판정은 `guard.judge.diagnose`에 P1 출력(SHA 대조)의 전체·하위 값과 P3 (B8 INT8, v3)를 넣어 한다.

P3 상한은 규칙 `stops.S2.p3_max_minutes`(30분)다. `gpu_launch`는 단계 실행 상한(S2 60분)만 보므로, 기동 때
`--budget-stage S2 --timeout-seconds 1800`을 준다. 기동 뒤 원장의 `gpu_start` 행에서 `budget_stage`가 S2이고
`timeout_seconds`가 1800 이하인지 확인한다.

    cd ml && CUDA_VISIBLE_DEVICES=0 python -m guard.gpu_launch start --run-id <ID> --budget-stage S2 \\
        --timeout-seconds 1800 --manifest <manifest> --frozen-record <동결 기록> --config <핀 JSON> \\
        --ledger <원장> --log <새 로그> -- \\
        python -m evaluation.top1_diagnosis.p3 --freeze <동결 기록> --freeze-sha <SHA256> --manifest <manifest> \\
        --dataset <aihub-union-build-v1> --v3 <v3 폴더> --b8 <B8 int8 폴더> --b8-fp <B8 FP 폴더> --pins <핀 JSON> \\
        --p1 <P1 출력> --p1-sha <SHA256> --out <결과.json> --ledger <원장> --run-id <ID>
"""

from __future__ import annotations

import argparse
import json
import sys
from collections import Counter
from pathlib import Path

from guard import judge
from guard.exit_codes import INPUT_REJECTED, GuardError, run_cli
from guard.judge import Rate

from . import common, v2eval
from .p1 import rate_doc
from .v2eval import _pin

MODELS = (("v3", "FP32"), ("B8", "INT8"), ("B8_FP", "FP32"))


def p1_rates(doc: dict) -> tuple[tuple[Rate, Rate], list[tuple[Rate, Rate]]]:
    """P1 출력에서 (B8 마스크, v3) 전체와 하위 값을 읽는다. P1 회복 판정은 마스크 값으로 한다(P1 `diagnose`와 같다)."""

    def pair(d: dict) -> tuple[Rate, Rate]:
        return (Rate(d["b8_masked"]["correct"], d["b8_masked"]["total"], d["b8_masked"]["precision"]),
                Rate(d["v3"]["correct"], d["v3"]["total"], d["v3"]["precision"]))

    p1 = doc["p1"]
    return pair(p1["full"]), [pair(s) for s in p1["subsets"]]


def measure(data: dict, models: dict[str, v2eval.Model], batch_size: int = 32, workers: int = 16) -> dict:
    """진단 절반의 기존396 Top1. `models`는 v3·B8·B8_FP다."""
    existing = models["v3"].codes
    known = set(existing)
    rows = [r for r in data["rows"] if r["code"] in known]
    if not rows:
        raise GuardError(INPUT_REJECTED, "기존396 코드의 평가 행이 없다")
    for name in ("B8", "B8_FP"):
        if not known <= set(models[name].codes):
            raise GuardError(INPUT_REJECTED, f"{name} 코드에 v3 코드가 모두 있지 않다")
    opener = v2eval.Opener(data["dataset"], data["blocked"])
    truth = [r["code"] for r in rows]
    result, per_class = {}, {}
    for name, precision in MODELS:
        model = models[name]
        lp = v2eval.log_probs(model, rows, opener, batch_size, workers)
        preds = v2eval.top1_codes(lp, model.codes)
        ok = [p == t for p, t in zip(preds, truth)]
        result[name] = rate_doc(Rate(sum(ok), len(rows), precision))
        if name != "v3":
            masked = v2eval.top1_codes(lp, model.codes, existing)
            result[f"{name}_masked396"] = rate_doc(Rate(sum(p == t for p, t in zip(masked, truth)), len(rows), precision))
        per_class[name] = dict(Counter(t for t, k in zip(truth, ok) if k))
    return {
        "rates": result,
        "images": len(data["rows"]), "existing396_images": len(rows), "bundles": len({r["bundle_id"] for r in rows}),
        "classes": len(set(truth)), "class_totals": dict(Counter(truth)), "class_correct": per_class,
        "opened_images": opener.opened, "blocked_images": len(data["blocked"]), "blocked_opened": 0,
        "model_runs": len(MODELS) * len(rows),
    }


def verdict(p3: dict, p1_doc: dict, rules: dict) -> dict:
    rates = {k: Rate(v["correct"], v["total"], v["precision"]) for k, v in p3["rates"].items()}
    full, subsets = p1_rates(p1_doc)
    recovered = judge.p1_recovered(*full, rules)
    if recovered is not p1_doc["p1"]["recovered"]:
        raise GuardError(INPUT_REJECTED, f"현재 규칙으로 다시 계산한 P1 회복({recovered})이 P1 출력의 판정"
                                         f"({p1_doc['p1']['recovered']})과 다르다. P1을 현재 규칙으로 다시 돌린다")
    return {"p3_b8_ge_v3": judge.p3_b8_ge_v3(rates["B8"], rates["v3"], rules),
            "p1_recovered": recovered,
            **judge.diagnose(full, subsets, (rates["B8"], rates["v3"]), rules)}


def load_models(args: argparse.Namespace, names: tuple[tuple[str, str], ...]) -> tuple[dict[str, v2eval.Model], dict]:
    """모델과, 원장에 남길 모델별 파일 SHA(P2처럼 사전 그대로)."""
    pins = json.loads(Path(args.pins).read_text(encoding="utf-8"))
    folders = {"v3": args.v3, "B8": args.b8, "B8_FP": getattr(args, "b8_fp", None)}
    used = {n: pins.get(n, {}) for n, _ in names}
    return {n: v2eval.load_model(n, p, folders[n], used[n]) for n, p in names}, used


def add_v2_args(parser: argparse.ArgumentParser) -> None:
    parser.add_argument("--freeze", required=True, help="분할 v2 동결 기록")
    parser.add_argument("--freeze-sha", required=True, help="동결 기록의 기대 SHA256")
    parser.add_argument("--manifest", required=True, help="동결 manifest")
    parser.add_argument("--dataset", required=True, help="labels.csv와 work1024가 있는 데이터셋 폴더")
    parser.add_argument("--v3", required=True, help="v3 모델 폴더")
    parser.add_argument("--b8", required=True, help="B8 INT8 모델 폴더")
    parser.add_argument("--pins", required=True, help="모델별 파일 SHA JSON. 예: {\"v3\": {\"model.onnx\": ...}}")
    parser.add_argument("--batch-size", type=int, default=32)
    parser.add_argument("--workers", type=int, default=16)


def main(argv: list[str] | None = None) -> None:
    parser = argparse.ArgumentParser(description="P3 도메인 진단(깨끗한 공통 test 진단 절반)")
    common.add_common_args(parser)
    add_v2_args(parser)
    parser.add_argument("--b8-fp", required=True, help="B8 FP 모델 폴더")
    parser.add_argument("--p1", required=True, help="P1 출력 JSON")
    parser.add_argument("--p1-sha", required=True, help="P1 출력의 기대 SHA256")
    args = parser.parse_args(argv)

    def compute(rules: dict) -> dict:
        _pin(Path(args.p1), args.p1_sha, "P1 출력")
        p1_doc = json.loads(Path(args.p1).read_text(encoding="utf-8"))
        data = v2eval.load(args.freeze, args.freeze_sha, args.manifest, args.dataset, "diagnosis")
        models, pins = load_models(args, MODELS)
        p3 = measure(data, models, args.batch_size, args.workers)
        inputs = {**data["inputs"], "p1_output": args.p1_sha, "model_pins": pins}
        return {"inputs": inputs, "split": rules["diagnosis"]["p3_compare"]["split"], "p3": p3,
                "diagnosis": verdict(p3, p1_doc, rules)}

    doc = common.run(args, "S2-P3", [args.freeze, args.manifest, args.dataset, args.p1, args.pins], compute)
    print({k: (v["correct"], v["total"]) for k, v in doc["p3"]["rates"].items()}, doc["diagnosis"])


if __name__ == "__main__":
    sys.exit(run_cli(main))

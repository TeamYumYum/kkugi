"""P1 사전 제한 진단(S15P31E101-433 플랜 2.3, 427 플랜 2.4).

411에 저장된 탐지 영역 점수에서 B8의 396코드 밖 점수를 지우고 기존79의 S1(탐지 경로 Top1)을 다시 센다.
모델을 실행하지 않는다. 마스크 전 B8·v3 Top1이 411 `per_truth`의 D1과 음식마다 같아야 진행한다.
판정은 `guard.judge.p1_recovered`(규칙 `diagnosis.p1_recovery_permille`)로 하고, 군집 하나를 뺀 하위 자료로 불안정을 본다.

    cd ml && python -m evaluation.top1_diagnosis.p1 --s411 <out-v1> --stage-summary-sha <SHA256> --out <결과.json> --ledger <원장> --run-id <ID>
"""

from __future__ import annotations

import argparse
import sys

from guard import judge
from guard import rules as rules_mod
from guard.exit_codes import INPUT_REJECTED, GuardError, run_cli
from guard.judge import Rate

from . import common, s411

# 411에서 B8은 MatMul 동적 int8 ONNX, v3는 fp32 ONNX다(427 플랜 2.1, g2-rules `baseline_precision`).
PRECISION = {"B8": "INT8", "v3": "FP32"}


def top1(scores: list[float], allowed: list[int] | None = None) -> int:
    """가장 높은 점수의 색인. 동점은 낮은 색인이 이긴다(411 `topk`의 (-점수, 색인) 정렬과 같다)."""
    indices = range(len(scores)) if allowed is None else allowed
    return min(indices, key=lambda i: (-scores[i], i))


def per_food(bundle: dict) -> list[dict]:
    """기존79 음식마다 마스크 전·후 B8 Top1과 v3 Top1. 미대응·미실행 음식은 모두 오답이다."""
    b8_codes, v3_codes = bundle["codes"]["B8"], bundle["codes"]["v3"]
    existing = set(v3_codes)
    mask = [i for i, c in enumerate(b8_codes) if c in existing]
    if len(mask) != len(existing):
        raise GuardError(INPUT_REJECTED, f"B8 코드에 v3 396코드가 모두 있지 않다: {len(mask)}/{len(existing)}")
    rows = []
    for f in bundle["foods"]:
        if f["name"] not in existing:
            continue
        row = {"id": f["id"], "cluster": f["cluster"], "name": f["name"], "roi": f["roi"],
               "b8_top1": None, "b8_masked_top1": None, "v3_top1": None}
        if f["roi"] is not None and not f["not_run"]:
            b8 = bundle["vectors"]["B8"][f["roi"]]
            row["b8_top1"] = b8_codes[top1(b8)]
            row["b8_masked_top1"] = b8_codes[top1(b8, mask)]
            row["v3_top1"] = v3_codes[top1(bundle["vectors"]["v3"][f["roi"]])]
        for key in ("b8", "b8_masked", "v3"):
            row[key + "_ok"] = row[key + "_top1"] == f["name"]
        for model, key in (("B8", "b8_ok"), ("v3", "v3_ok")):
            if row[key] != f["d1_411"][model]:
                raise GuardError(INPUT_REJECTED, f"{model} Top1 재계산이 411 D1과 다르다: {f['id']}")
        rows.append(row)
    return rows


def rates(rows: list[dict]) -> dict[str, Rate]:
    n = len(rows)
    if n == 0:
        raise GuardError(INPUT_REJECTED, "기존79 음식이 없다")
    return {"b8": Rate(sum(r["b8_ok"] for r in rows), n, PRECISION["B8"]),
            "b8_masked": Rate(sum(r["b8_masked_ok"] for r in rows), n, PRECISION["B8"]),
            "v3": Rate(sum(r["v3_ok"] for r in rows), n, PRECISION["v3"])}


def rate_doc(r: Rate) -> dict:
    return {"correct": r.correct, "total": r.total, "precision": r.precision}


def diagnose(bundle: dict, rules: dict) -> dict:
    rows = per_food(bundle)
    full = rates(rows)
    clusters = sorted({r["cluster"] for r in rows})
    expected = int(rules_mod.require(rules, "diagnosis", "clusters"))
    if len(clusters) != expected:
        raise GuardError(INPUT_REJECTED, f"하위 자료는 군집 수 {expected}개다: {len(clusters)}")
    recovered = judge.p1_recovered(full["b8_masked"], full["v3"], rules)
    subsets = []
    for c in clusters:
        sub = rates([r for r in rows if r["cluster"] != c])
        subsets.append({"dropped_cluster": c, "recovered": judge.p1_recovered(sub["b8_masked"], sub["v3"], rules),
                        **{k: rate_doc(v) for k, v in sub.items()}})
    return {
        "metric": rules_mod.require(rules, "diagnosis", "p1_metric"),
        "recovery_permille": rules["diagnosis"]["p1_recovery_permille"],
        "model_runs": 0,
        "full": {k: rate_doc(v) for k, v in full.items()},
        "recovered": recovered,
        "unstable": any(s["recovered"] != recovered for s in subsets),
        "subsets": subsets,
        "gained_by_mask": sorted(r["id"] for r in rows if r["b8_masked_ok"] and not r["b8_ok"]),
        "foods": rows,
    }


def main(argv: list[str] | None = None) -> None:
    parser = argparse.ArgumentParser(description="P1 사전 제한 진단")
    common.add_s411_args(parser)
    common.add_common_args(parser)
    args = parser.parse_args(argv)

    def compute(rules: dict) -> dict:
        bundle = s411.load(args.s411, args.stage_summary_sha)
        return {"inputs": bundle["inputs"], "p1": diagnose(bundle, rules)}

    doc = common.run(args, "S2-P1", [], compute)
    p1 = doc["p1"]
    print({"b8": p1["full"]["b8"], "b8_masked": p1["full"]["b8_masked"], "v3": p1["full"]["v3"],
           "recovered": p1["recovered"], "unstable": p1["unstable"]})


if __name__ == "__main__":
    sys.exit(run_cli(main))

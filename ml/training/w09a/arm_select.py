"""팔 선택(`arms`)과 개선 판정(`judge`)(S15P31E101-434 플랜 2.5·2.6, 규칙 `selection`·`judgement.improvement`).

    python -m training.w09a.arm_select arms --a0 <A0 FP 평가> --arm A1-1:1=<평가> --arm A1-3:1=<평가> \\
        --out <결과.json> --ledger L --run-id R
    python -m training.w09a.arm_select judge --candidate <후보 INT8 평가> --baseline <B8 INT8 평가> --out ... --ledger L --run-id R

입력은 `eval_v2val`의 결과 JSON이다. 선택은 규칙 `selection.arm_metric`(v2 val 탐지 크롭 Top5)으로 하고, 가장 좋은 팔과의
차이가 `tie_permille` 이내인 팔끼리는 `tie_breaker`(v2 val 기존396 Top1)로 고른다. 그래도 같으면 먼저 준 팔이다. 학습 중
멈춘 팔은 고르지 않는다. 고른 팔의 지표가 A0보다 높지 않으면 "후보 없음"이다. 비교는 정수 개수로 한다.
개선 판정은 `guard.judge.improvement`를 그대로 부른다.
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

from guard import judge
from guard import rules as rules_mod
from guard.exit_codes import INPUT_REJECTED, GuardError

from . import common

METRIC_KEYS = {"v2_val_detected_crop_top5": "det_top5", "v2_val_existing396_top1": "existing396_top1",
               "detected_crop_top5": "det_top5", "gt_crop_top5": "gt_top5"}


def rate(doc: dict, metric: str, precision: str | None = None) -> judge.Rate:
    key = METRIC_KEYS.get(metric)
    if key is None:
        raise GuardError(INPUT_REJECTED, f"규칙의 지표 이름을 모른다: {metric}")
    m = doc["metrics"][key]
    return judge.Rate(m["correct"], m["n"], precision)


def same_inputs(docs: list[tuple[str, dict]], metrics: list[str]) -> None:
    """모든 평가가 같은 val 행·크롭 원천에서, 같은 분모로 쟀는지 본다. 다르면 코드 2(434 리뷰 F5)."""
    for key in ("labels_csv", "crop_source"):
        values = {n: d["inputs"].get(key) for n, d in docs}
        if len(set(values.values())) != 1 or None in values.values():
            raise GuardError(INPUT_REJECTED, f"평가 입력 {key}가 서로 다르다: {values}")
    for metric in metrics:
        ns = {n: d["metrics"][METRIC_KEYS[metric]]["n"] for n, d in docs}
        if len(set(ns.values())) != 1:
            raise GuardError(INPUT_REJECTED, f"{metric}의 분모가 서로 다르다: {ns}")


def choose(a0: dict, arms: list[tuple[str, dict]], rules: dict) -> dict:
    sel = rules_mod.require(rules, "selection")
    want = sel["train_compare_precision"]
    wrong = [n for n, d in [("A0", a0), *arms] if d["precision"] != want]
    if wrong:
        raise GuardError(INPUT_REJECTED, f"팔 비교는 {want}끼리 한다: {wrong}")
    metric, tie, breaker = sel["arm_metric"], int(sel["tie_permille"]), sel["tie_breaker"]
    same_inputs([("A0", a0), *arms], [metric, breaker])
    untracked = [n for n, d in arms if not d["inputs"].get("train_result")]
    if untracked:  # 학습 중 멈춘 팔을 빼려면 학습 결과가 평가에 이어져 있어야 한다
        raise GuardError(INPUT_REJECTED, f"A0이 아닌 팔은 --train-result로 학습 결과를 이어 평가해야 한다: {untracked}")
    live = [(n, d) for n, d in arms if not d.get("train_stopped")]
    stopped = [n for n, d in arms if d.get("train_stopped")]
    table = {n: {"metric": d["metrics"][METRIC_KEYS[metric]], "tie_breaker": d["metrics"][METRIC_KEYS[breaker]],
                 "stopped": d.get("train_stopped")} for n, d in arms}
    if not live:
        return {"chosen": None, "reason": "모든 팔이 학습 중 멈췄다", "table": table, "stopped": stopped}
    top = live[0][1]
    for _, d in live[1:]:
        if judge.diff_gt(rate(d, metric), rate(top, metric), 0):
            top = d
    tied = [(n, d) for n, d in live if not judge.diff_gt(rate(top, metric), rate(d, metric), tie)]
    chosen_name, chosen = tied[0]
    for n, d in tied[1:]:
        if judge.diff_gt(rate(d, breaker), rate(chosen, breaker), 0):
            chosen_name, chosen = n, d
    beats_a0 = judge.diff_gt(rate(chosen, metric), rate(a0, metric), 0)
    return {"chosen": chosen_name if beats_a0 else None,
            "reason": "선택 지표" if len(tied) == 1 else f"{tie}‰ 이내 동률을 {breaker}로 고름",
            "best_beats_a0": beats_a0, "best": chosen_name, "tied": [n for n, _ in tied], "stopped": stopped,
            "a0": {"metric": a0["metrics"][METRIC_KEYS[metric]], "tie_breaker": a0["metrics"][METRIC_KEYS[breaker]]},
            "metric": metric, "tie_permille": tie, "tie_breaker_metric": breaker, "table": table}


def improvement(candidate: dict, baseline: dict, rules: dict) -> dict:
    cfg = rules_mod.require(rules, "judgement", "improvement")
    same_inputs([("candidate", candidate), ("baseline", baseline)], [cfg["must_rise"], cfg["guard_metric"]])
    return judge.improvement(rate(candidate, cfg["must_rise"], candidate["precision"]),
                             rate(baseline, cfg["must_rise"], baseline["precision"]),
                             rate(candidate, cfg["guard_metric"], candidate["precision"]),
                             rate(baseline, cfg["guard_metric"], baseline["precision"]), rules)


def _load(path: str) -> tuple[dict, str]:
    sha = common.pin(path, None, "평가 결과")
    return json.loads(Path(path).read_text(encoding="utf-8")), sha


def main(argv: list[str] | None = None) -> dict:
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    sub = parser.add_subparsers(dest="cmd", required=True)
    a = sub.add_parser("arms")
    a.add_argument("--a0", required=True)
    a.add_argument("--arm", action="append", required=True, help="이름=평가 결과 JSON")
    a.add_argument("--out", required=True)
    common.add_common_args(a)
    j = sub.add_parser("judge")
    j.add_argument("--candidate", required=True)
    j.add_argument("--baseline", required=True)
    j.add_argument("--out", required=True)
    common.add_common_args(j)
    args = parser.parse_args(argv)

    if args.cmd == "arms":
        arm_paths = [tuple(x.split("=", 1)) for x in args.arm]
        if any(len(p) != 2 for p in arm_paths) or len({n for n, _ in arm_paths}) != len(arm_paths):
            raise GuardError(INPUT_REJECTED, f"--arm은 서로 다른 이름=경로다: {args.arm}")

        def compute(rules: dict):
            a0, a0_sha = _load(args.a0)
            arms = [(n, _load(p)) for n, p in arm_paths]
            doc = choose(a0, [(n, d) for n, (d, _) in arms], rules)
            return {"inputs": {"a0": a0_sha, "arms": {n: s for n, (_, s) in arms}}, "selection": doc}, []

        doc = common.run(args, "S4-select", [args.out], [args.a0, *[p for _, p in arm_paths]], compute)
        print(doc["selection"]["chosen"], doc["selection"]["reason"])
    else:
        def compute(rules: dict):
            cand, cs = _load(args.candidate)
            base, bs = _load(args.baseline)
            return {"inputs": {"candidate": cs, "baseline": bs}, "improvement": improvement(cand, base, rules)}, []

        doc = common.run(args, "S8-judge", [args.out], [args.candidate, args.baseline], compute)
        print(doc["improvement"])
    return doc


if __name__ == "__main__":
    sys.exit(common.cli(main))

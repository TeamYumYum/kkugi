"""S7 판정(S15P31E101-436 플랜 2.7): 결과를 보기 전에 커밋한 기준 파일로 후보를 판정한다.

    python -m training.w09b.s7_judge --criteria ml/training/configs/w09b_s7_criteria.json \\
        --baseline <시작 가중치 v2 val 평가.json> --candidate <후보 v2 val 평가.json> --new <후보 신규 평가.json> \\
        --out <판정.json> --ledger L --run-id R

기준 파일의 `baseline.eval_sha256`은 시작 가중치 평가 파일과 같아야 한다(코드 4). 두 v2 val 평가는 같은 labels.csv·크롭
원천·정밀도로 잰 것이어야 한다(코드 2). 회귀 지표는 v2 val에서 시작 가중치 대비 하락이 천분율 상한 이하여야 한다.
신규 클래스는 이름마다 val n이 표본 하한 이상이고 Top1이 기준 이상이어야 한다. 하나라도 어긋나면 `pass`가 false다.
비교는 정수 개수와 분모로 한다.
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

from guard import judge
from guard.exit_codes import INPUT_PIN_MISMATCH, INPUT_REJECTED, GuardError
from training.w09a import common

JIRA = "S15P31E101-436"
REGRESSION_METRICS = ("existing396_top1", "det_top5", "gt_top5", "gt_top1")


def dropped_more(base: dict, cur: dict, permille: int) -> bool:
    """cur 비율이 base 비율보다 permille‰ 넘게 낮은가: cc/cn < bc/bn − p/1000을 정수로 비교한다."""
    bc, bn, cc, cn = base["correct"], base["n"], cur["correct"], cur["n"]
    if bn <= 0 or cn <= 0:
        raise GuardError(INPUT_REJECTED, f"분모가 0이다: {base} {cur}")
    return 1000 * cc * bn < 1000 * bc * cn - permille * bn * cn


def load_criteria(path: Path) -> dict:
    doc = json.loads(path.read_text(encoding="utf-8"))
    reg = doc.get("regression") or {}
    unknown = sorted(set(reg) - set(REGRESSION_METRICS))
    if unknown or not reg or any(type(v) is not int or v < 0 for v in reg.values()):
        raise GuardError(INPUT_REJECTED, f"regression은 {REGRESSION_METRICS} 중 지표 → 0 이상의 정수 천분율이다: {reg}")
    new = doc.get("new_classes") or {}
    if type(new.get("min_top1_permille")) is not int or not 0 <= new["min_top1_permille"] <= 1000:
        raise GuardError(INPUT_REJECTED, f"new_classes.min_top1_permille은 0~1000 정수다: {new}")
    if not (doc.get("baseline") or {}).get("eval_sha256"):
        raise GuardError(INPUT_REJECTED, "baseline.eval_sha256이 없다")
    return doc


def decide(criteria: dict, base: dict, cand: dict, new: dict, rules: dict) -> dict:
    for key in ("labels_csv", "crop_source", "existing_classes"):
        if base["inputs"].get(key) != cand["inputs"].get(key):
            raise GuardError(INPUT_REJECTED, f"두 v2 val 평가의 입력 {key}가 다르다. 같은 평가 자료로 다시 잰다")
    if base.get("backend") != cand.get("backend") or cand.get("backend") != new.get("backend"):
        raise GuardError(INPUT_REJECTED, "평가 백엔드가 서로 다르다(같은 백엔드로 잰다)")
    for key in ("model", "checkpoint"):  # 리뷰 F2: 후보의 두 평가는 같은 모델이어야 한다
        if cand["inputs"].get(key) != new["inputs"].get(key):
            raise GuardError(INPUT_REJECTED, f"후보 v2 val 평가와 신규 평가의 {key} SHA가 다르다")
    precision = criteria.get("precision", "FP")
    if {base.get("precision"), cand.get("precision"), new.get("precision")} != {precision}:
        raise GuardError(INPUT_REJECTED, f"평가 정밀도가 기준 {precision}과 다르다")
    checks = []
    for metric, permille in sorted(criteria["regression"].items()):
        b, c = base["metrics"][metric], cand["metrics"][metric]
        bad = dropped_more(b, c, permille)
        checks.append({"metric": metric, "baseline": b, "candidate": c, "max_drop_permille": permille, "pass": not bad})
    min_top1 = criteria["new_classes"]["min_top1_permille"]
    for code, v in sorted(new["new_classes"].items()):
        short = judge.sample_short(v["n"], rules)
        ok = not short and 1000 * v["top1"] >= min_top1 * v["n"]
        checks.append({"metric": f"new_top1:{code}", "name": v["name"], "n": v["n"], "top1": v["top1"], "top5": v["top5"],
                       "sample_short": short, "min_top1_permille": min_top1, "pass": ok})
    return {"pass": all(c["pass"] for c in checks), "checks": checks}


def main(argv: list[str] | None = None) -> dict:
    parser = argparse.ArgumentParser(description=__doc__.split("\n")[0])
    parser.add_argument("--criteria", required=True)
    parser.add_argument("--criteria-sha", required=True, help="결과 전에 커밋한 기준 파일의 SHA256(리뷰 F3)")
    parser.add_argument("--baseline", required=True)
    parser.add_argument("--candidate", required=True)
    parser.add_argument("--new", required=True)
    parser.add_argument("--out", required=True)
    common.add_common_args(parser)
    args = parser.parse_args(argv)

    def compute(rules: dict):
        inputs = {"criteria": common.pin(args.criteria, args.criteria_sha, "S7 기준 파일")}
        criteria = load_criteria(Path(args.criteria))
        inputs.update(baseline=common.pin(args.baseline, criteria["baseline"]["eval_sha256"], "시작 가중치 평가"),
                      candidate=common.pin(args.candidate, None, "후보 v2 val 평가"),
                      new=common.pin(args.new, None, "후보 신규 클래스 평가"))
        docs = [json.loads(Path(p).read_text(encoding="utf-8")) for p in (args.baseline, args.candidate, args.new)]
        if docs[1].get("rules_sha256") != docs[2].get("rules_sha256"):
            raise GuardError(INPUT_PIN_MISMATCH, "후보의 두 평가가 서로 다른 규칙으로 쟀다")
        result = decide(criteria, *docs, rules)
        return {"inputs": inputs, **result}, []

    doc = common.run(args, "S7-judge", [args.out], [args.criteria, args.baseline, args.candidate, args.new], compute, jira=JIRA)
    print(json.dumps({"pass": doc["pass"], "failed": [c["metric"] for c in doc["checks"] if not c["pass"]]}, ensure_ascii=False))
    return doc


if __name__ == "__main__":
    sys.exit(common.cli(main))

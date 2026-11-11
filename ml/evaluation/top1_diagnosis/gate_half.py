"""게이트 절반 기존396 회귀 게이트(S15P31E101-627, 427 플랜 2.7·T15·T28·T30).

분할 v2 깨끗한 공통 test의 **게이트 절반**에서 S8을 통과한 후보 INT8, v3 FP32, Production FP32의 기존396 Top1을 같은
행으로 잰다. 기존396은 v3 `classes.json`의 코드이고, 각 모델의 Top1은 그 모델의 전체 코드에서 고른다(P3의 B8과 같다).
판정은 `guard.judge.regression`이다. 통과는 후보가 v3 이상이고 Production 이상인 것이다. 기준보다 5%p 넘게 떨어진
클래스 목록은 보고용이다. 진단 절반·나머지 test·val 사진은 막힌 경로이고 열지 않는다.

게이트 절반은 최종 후보 하나에 **한 번만** 쓴다(427 T28). 접근 원장은 D6과 같은 규칙 `d6.access_ledger` 하나다.
사진을 열기 전에 원장 잠금 안에서 `G2-gate-access` 행과 원장 밖 표지 파일(`<원장>.gate-anchor.json`)을 본다. 하나라도
있으면 코드 6으로 멈추고, 없으면 그 행과 표지를 먼저 쓴다. 계산이 실패해도 접근은 1회다.
후보 핀은 S8 `requant check` 출력(후보 묶음)의 `int8/` 파일 SHA, 후보 폴더 `requant.json`의 기록과 같아야 하고,
원장에 그 S8 출력의 `S8-check` 행이 있어야 한다.

    cd ml && CUDA_VISIBLE_DEVICES=0 python -m guard.gpu_launch start --run-id <ID> --budget-stage S8 ... -- \\
        python -m evaluation.top1_diagnosis.gate_half --freeze <동결 기록> --freeze-sha <SHA256> --manifest <manifest> \\
        --dataset <aihub-union-build-v1> --candidate <후보 int8 폴더> --s8 <S8 check 출력> --s8-sha <SHA256> \\
        --v3 <v3 폴더> --production <Production 폴더> --pins <핀 JSON> --out <결과.json> --ledger <원장> --run-id <ID>
"""

from __future__ import annotations

import argparse
import json
import os
import sys
from collections import Counter
from pathlib import Path

from guard import judge
from guard import rules as rules_mod
from guard.exit_codes import G3_INVALID, INPUT_PIN_MISMATCH, INPUT_REJECTED, LEDGER_INTEGRITY, GuardError, run_cli
from guard.g3_record import access_ledger_path
from guard.judge import Rate
from guard.ledger import Ledger, contains_head

from . import common, v2eval
from .p1 import rate_doc
from .v2eval import MODEL_FILES, _pin

JIRA = "S15P31E101-627"
STAGE = "G2-gate"
ACCESS_STAGE = "G2-gate-access"
MODELS = (("candidate", "INT8"), ("v3", "FP32"), ("production", "FP32"))
CPU_BUDGET = 48  # 서버 규칙: 전처리 스레드와 onnxruntime 연산 스레드 합. 모델은 하나씩 돈다


def check_s8(s8: dict, s8_sha: str, candidate_pins: dict[str, str], candidate_dir: Path, rows: list[dict]) -> None:
    """후보가 S8을 통과한 묶음의 INT8 모델인지 본다(리뷰 F2).

    - S8 출력이 통과한 `requant check` 결과이고, 원장에 그 출력 SHA의 `S8-check` 행(종료 코드 0)이 있다. 아니면 코드 2.
    - 후보 폴더의 `requant.json`이 묶음의 `int8/requant.json`과 같고, 그 `int8` 세 파일 SHA가 후보 핀·묶음 파일과 같다.
      다르면 코드 4. `requant.json`은 양자화 때 세 파일을 함께 기록하므로 묶음에 다른 파일을 준 실수를 잡는다.
    """
    if s8.get("stage") != "S8-check" or s8.get("gap", {}).get("over_limit") is not False:
        raise GuardError(INPUT_REJECTED, "S8 출력이 통과한 `requant check` 결과가 아니다")
    if not any(r.get("stage") == "S8-check" and r.get("output_sha") == s8_sha and r.get("exit_code") == 0 for r in rows):
        raise GuardError(INPUT_REJECTED, "원장에 이 S8 출력의 `S8-check` 행(종료 코드 0)이 없다")
    files = s8.get("files", {})
    requant = Path(candidate_dir) / "requant.json"
    _pin(requant, files.get("int8/requant.json") or "", "후보 requant.json")
    recorded = json.loads(requant.read_text(encoding="utf-8")).get("int8", {})
    wrong = [f for f in MODEL_FILES if not files.get(f"int8/{f}") == recorded.get(f) == candidate_pins.get(f)]
    if wrong:
        raise GuardError(INPUT_PIN_MISMATCH, f"후보 핀·S8 묶음·requant.json의 int8 파일 SHA가 다르다: {wrong}")


def check_codes(models: dict[str, v2eval.Model]) -> list[str]:
    existing = models["v3"].codes
    for name in ("candidate", "production"):
        if not set(existing) <= set(models[name].codes):
            raise GuardError(INPUT_REJECTED, f"{name} 코드에 v3 코드가 모두 있지 않다")
    return existing


def anchor_path(ledger: Ledger) -> Path:
    return ledger.path.with_name(ledger.path.name + ".gate-anchor.json")


def check_ledger(ledger: Ledger, rules: dict, rows: list[dict]) -> None:
    """접근 원장이 규칙 `d6.access_ledger` 하나이고, 표지 파일과 원장 행 기준으로 아직 접근하지 않았는지 본다(리뷰 F1).

    D6 1회 제한(`guard.g3_record.check_access`)과 같은 방식이다. 다른 원장 경로는 코드 6, 표지 뒤 원장이 짧아지거나
    고쳐졌으면 코드 10, 이미 접근했으면 코드 6이다.
    """
    if Path(os.path.realpath(ledger.path)) != access_ledger_path(rules):
        raise GuardError(G3_INVALID, f"게이트 절반 접근 원장은 {access_ledger_path(rules)} 하나다: {ledger.path}")
    anchor = anchor_path(ledger)
    if anchor.exists():
        try:
            mark = json.loads(anchor.read_text(encoding="utf-8"))
            count, head = int(mark["ledger_rows"]), str(mark["ledger_head"])
        except (OSError, ValueError, KeyError, TypeError) as e:
            raise GuardError(LEDGER_INTEGRITY, f"게이트 표지 파일을 읽지 못했다: {e}") from e
        if not contains_head(rows, count, head):
            raise GuardError(LEDGER_INTEGRITY, "게이트 표지 뒤 원장이 짧아지거나 고쳐졌다")
        raise GuardError(G3_INVALID, "게이트 절반 접근 횟수가 이미 소진됐다(표지 파일 있음)")
    prior = [r["run_id"] for r in rows if r.get("stage") == ACCESS_STAGE]
    if prior:
        raise GuardError(G3_INVALID, f"게이트 절반 접근 횟수가 이미 소진됐다: {prior}")


def claim_access(ledger_path: str, rules: dict, run_id: str, rules_sha: str, inputs: dict) -> None:
    """게이트 절반 접근을 원장에 한 번만 남긴다. 확인, 행 추가, 표지 파일 쓰기를 같은 잠금 안에서 한다."""
    ledger = Ledger(ledger_path)
    with ledger.transaction() as tx:
        check_ledger(ledger, rules, tx.rows)
        tx.append({"run_id": run_id, "jira": JIRA, "stage": ACCESS_STAGE, "rules_sha": rules_sha, "inputs": inputs,
                   "note": "깨끗한 공통 test 게이트 절반, 최종 후보 1회(427 T28)"})
        count, head = tx.head()
        with open(anchor_path(ledger), "x", encoding="utf-8") as f:
            json.dump({"ledger_rows": count, "ledger_head": head, "run_id": run_id}, f, ensure_ascii=False)


def measure(data: dict, models: dict[str, v2eval.Model], batch_size: int = 32, workers: int = 16) -> dict:
    existing = check_codes(models)
    known = set(existing)
    rows = [r for r in data["rows"] if r["code"] in known]
    if not rows:
        raise GuardError(INPUT_REJECTED, "기존396 코드의 평가 행이 없다")
    opener = v2eval.Opener(data["dataset"], data["blocked"])
    truth = [r["code"] for r in rows]
    rates, per_class = {}, {}
    for name, precision in MODELS:
        model = models[name]
        lp = v2eval.log_probs(model, rows, opener, batch_size, workers)
        ok = [p == t for p, t in zip(v2eval.top1_codes(lp, model.codes), truth)]
        rates[name] = rate_doc(Rate(sum(ok), len(rows), precision))
        if name != "v3":
            masked = v2eval.top1_codes(lp, model.codes, existing)
            rates[f"{name}_masked396"] = rate_doc(Rate(sum(p == t for p, t in zip(masked, truth)), len(rows), precision))
        per_class[name] = dict(Counter(t for t, k in zip(truth, ok) if k))
    return {"rates": rates, "images": len(data["rows"]), "existing396_images": len(rows),
            "bundles": len({r["bundle_id"] for r in rows}), "classes": len(set(truth)), "class_totals": dict(Counter(truth)),
            "class_correct": per_class, "opened_images": opener.opened, "blocked_images": len(data["blocked"]),
            "blocked_opened": 0}


def verdict(m: dict, rules: dict) -> dict:
    totals = m["class_totals"]
    precision = dict(MODELS)
    rates = {n: Rate(m["rates"][n]["correct"], m["rates"][n]["total"], m["rates"][n]["precision"]) for n, _ in MODELS}
    per_class = {n: {c: Rate(m["class_correct"][n].get(c, 0), t, precision[n]) for c, t in totals.items()} for n, _ in MODELS}
    result = judge.regression(rates["candidate"], rates["v3"], rates["production"], per_class, rules)
    result["class_drop_detail"] = {
        base: [{"code": c, "n": totals[c], base: per_class[base][c].correct, "candidate": per_class["candidate"][c].correct}
               for c in codes] for base, codes in result["class_drops"].items()}
    return result


def main(argv: list[str] | None = None) -> None:
    parser = argparse.ArgumentParser(description="게이트 절반 기존396 회귀 게이트(최종 후보 1회)")
    common.add_common_args(parser)
    parser.add_argument("--freeze", required=True, help="분할 v2 동결 기록")
    parser.add_argument("--freeze-sha", required=True, help="동결 기록의 기대 SHA256")
    parser.add_argument("--manifest", required=True, help="동결 manifest")
    parser.add_argument("--dataset", required=True, help="labels.csv와 work1024가 있는 데이터셋 폴더")
    parser.add_argument("--candidate", required=True, help="S8을 통과한 후보 INT8 모델 폴더")
    parser.add_argument("--s8", required=True, help="S8 `requant check` 출력(후보 묶음)")
    parser.add_argument("--s8-sha", required=True, help="S8 출력의 기대 SHA256")
    parser.add_argument("--v3", required=True, help="v3 모델 폴더")
    parser.add_argument("--production", required=True, help="Production 모델 폴더(통합 T fp32)")
    parser.add_argument("--pins", required=True, help="모델별 파일 SHA JSON. 예: {\"candidate\": {\"model.onnx\": ...}}")
    parser.add_argument("--batch-size", type=int, default=32)
    parser.add_argument("--workers", type=int, default=8, help="전처리 스레드 수")
    parser.add_argument("--ort-threads", type=int, default=8, help="onnxruntime 연산 스레드 수")
    args = parser.parse_args(argv)
    if args.workers < 1 or args.ort_threads < 1 or args.workers + args.ort_threads > CPU_BUDGET:
        raise GuardError(INPUT_REJECTED, f"CPU 스레드 workers {args.workers} + ort-threads {args.ort_threads}가 {CPU_BUDGET}을 넘는다")

    def compute(rules: dict) -> dict:
        _pin(Path(args.s8), args.s8_sha, "S8 출력")
        ledger = Ledger(args.ledger)
        rows = ledger.rows()
        check_ledger(ledger, rules, rows)  # 접근 원장·횟수를 모델과 사진을 열기 전에 먼저 본다
        pins = json.loads(Path(args.pins).read_text(encoding="utf-8"))
        check_s8(json.loads(Path(args.s8).read_text(encoding="utf-8")), args.s8_sha, pins.get("candidate", {}),
                 Path(args.candidate), rows)
        data = v2eval.load(args.freeze, args.freeze_sha, args.manifest, args.dataset, "gate")
        folders = {"candidate": args.candidate, "v3": args.v3, "production": args.production}
        models = {n: v2eval.load_model(n, p, folders[n], pins.get(n, {}), args.ort_threads) for n, p in MODELS}
        check_codes(models)
        inputs = {**data["inputs"], "s8": args.s8_sha, "model_pins": {n: pins.get(n, {}) for n, _ in MODELS}}
        claim_access(args.ledger, rules, args.run_id, rules_mod.sha256_file(args.rules), inputs)
        m = measure(data, models, args.batch_size, args.workers)
        return {"inputs": inputs, "split": rules["judgement"]["regression"]["split"], "gate": m,
                "regression": verdict(m, rules)}

    doc = common.run(args, STAGE, [args.freeze, args.manifest, args.dataset, args.s8, args.pins, args.candidate, args.v3,
                                   args.production], compute, jira=JIRA)
    print({k: (v["correct"], v["total"]) for k, v in doc["gate"]["rates"].items()},
          {k: doc["regression"][k] for k in ("pass", "ge_v3", "ge_production", "class_drops")})


if __name__ == "__main__":
    sys.exit(run_cli(main))

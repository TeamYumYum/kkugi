"""P4 사전 보정 진단(S15P31E101-433, 427 플랜 2.4).

학습 없이 B8 INT8의 로그 확률에서 `τ·log(학습 사전확률)`을 빼서 기존396 Top1이 회복되는지 v2 val에서 본다.
사전확률은 B8이 학습한 `labels.csv`의 train 행 클래스별 장수다(0장이면 1장으로 본다). B는 `class_balance_power` 0.5로
표본을 뽑았으므로 실제 학습 분포는 장수^0.5에 비례한다. 로그를 취하면 상수배라 τ의 척도만 바뀐다.
τ는 −`TAU_MAX`부터 `TAU_MAX`까지 `TAU_STEP` 간격으로 v2 val에서만 고른다. τ>0은 드문 클래스를, τ<0은 흔한 클래스를
올린다. 기존396 Top1이 가장 높은 τ를 고르고, 동점이면 |τ|가 작은 쪽, 그다음 음수 쪽이다.
신규 클래스(v3에 없는 코드) Top1과 전체 Top1도 τ마다 함께 내서 보정의 대가를 본다. test 묶음은 열지 않는다.

P4에는 규칙의 회복 기준이 없다. 그래서 판정 대신 보정 뒤 B8과 v3의 차이, P1 회복 기준(`p1_recovery_permille`)을
v2 val에 그대로 적용한 참고 값을 낸다.

    cd ml && CUDA_VISIBLE_DEVICES="" python -m evaluation.top1_diagnosis.p4 --freeze <동결 기록> --freeze-sha <SHA256> \\
        --manifest <manifest> --dataset <aihub-union-build-v1> --v3 <v3 폴더> --b8 <B8 int8 폴더> --pins <핀 JSON> \\
        --out <결과.json> --ledger <원장> --run-id <ID>
"""

from __future__ import annotations

import argparse
import sys

import numpy as np

from guard import judge
from guard.exit_codes import INPUT_REJECTED, GuardError, run_cli
from guard.judge import Rate

from . import common, v2eval
from .p1 import rate_doc
from .p3 import add_v2_args, load_models

MODELS = (("v3", "FP32"), ("B8", "INT8"))
TAU_STEP = 5  # 백분율 단위. τ = −2.00, −1.95, ..., 2.00
TAU_MAX = 200


def log_prior(codes: list[str], train_counts: dict[str, int]) -> np.ndarray:
    counts = np.array([max(train_counts.get(c, 0), 1) for c in codes], dtype=np.float64)
    return np.log(counts / counts.sum())


def sweep(lp: np.ndarray, codes: list[str], truth: list[str], existing: set[str], prior: np.ndarray) -> list[dict]:
    """τ마다 기존396·신규·전체 Top1 정답 수."""
    truth_idx = np.array([codes.index(t) for t in truth])
    is_existing = np.array([t in existing for t in truth])
    out = []
    for tau in range(-TAU_MAX, TAU_MAX + 1, TAU_STEP):
        ok = np.argmax(lp - (tau / 100) * prior, axis=1) == truth_idx
        out.append({"tau_percent": tau, "existing396": int(ok[is_existing].sum()), "new": int(ok[~is_existing].sum()),
                    "all": int(ok.sum())})
    return out


def measure(data: dict, models: dict[str, v2eval.Model], rules: dict, batch_size: int = 32, workers: int = 16) -> dict:
    b8, v3 = models["B8"], models["v3"]
    existing = set(v3.codes)
    if not existing <= set(b8.codes):
        raise GuardError(INPUT_REJECTED, "B8 코드에 v3 코드가 모두 있지 않다")
    rows = [r for r in data["rows"] if r["code"] in set(b8.codes)]
    old_rows = [r for r in rows if r["code"] in existing]
    if not old_rows:
        raise GuardError(INPUT_REJECTED, "기존396 코드의 val 행이 없다")
    opener = v2eval.Opener(data["dataset"], data["blocked"])
    truth = [r["code"] for r in rows]
    n_old, n_new = len(old_rows), len(rows) - len(old_rows)

    v3_preds = v2eval.top1_codes(v2eval.log_probs(v3, old_rows, opener, batch_size, workers), v3.codes)
    v3_rate = Rate(sum(p == r["code"] for p, r in zip(v3_preds, old_rows)), n_old, "FP32")
    table = sweep(v2eval.log_probs(b8, rows, opener, batch_size, workers), b8.codes, truth, existing,
                  log_prior(b8.codes, data["train_counts"]))
    best = max(table, key=lambda t: (t["existing396"], -abs(t["tau_percent"]), -t["tau_percent"]))
    zero = next(t for t in table if t["tau_percent"] == 0)
    raw, adjusted = Rate(zero["existing396"], n_old, "INT8"), Rate(best["existing396"], n_old, "INT8")
    threshold = int(rules["diagnosis"]["p1_recovery_permille"])
    return {
        "images": len(data["rows"]), "b8_class_images": len(rows), "existing396_images": n_old, "new_class_images": n_new,
        "opened_images": opener.opened, "blocked_images": len(data["blocked"]), "blocked_opened": 0,
        "model_runs": n_old + len(rows), "tau_grid_percent": [-TAU_MAX, TAU_MAX, TAU_STEP],
        "v3": rate_doc(v3_rate), "b8_raw": rate_doc(raw), "b8_adjusted": rate_doc(adjusted), "best_tau_percent": best["tau_percent"],
        "new_class_top1": {"raw": zero["new"], "adjusted": best["new"], "total": n_new},
        "table": table,
        "reference": {"rule": None, "adjusted_ge_v3": judge.diff_ge(adjusted, v3_rate, 0),
                      "raw_within_p1_threshold": judge.diff_ge(raw, v3_rate, threshold),
                      "adjusted_within_p1_threshold": judge.diff_ge(adjusted, v3_rate, threshold),
                      "p1_recovery_permille": threshold},
    }


def main(argv: list[str] | None = None) -> None:
    parser = argparse.ArgumentParser(description="P4 사전 보정 진단(v2 val)")
    common.add_common_args(parser)
    add_v2_args(parser)
    args = parser.parse_args(argv)

    def compute(rules: dict) -> dict:
        data = v2eval.load(args.freeze, args.freeze_sha, args.manifest, args.dataset, "val")
        models, pins = load_models(args, MODELS)
        p4 = measure(data, models, rules, args.batch_size, args.workers)
        return {"inputs": {**data["inputs"], "model_pins": pins}, "split": "v2_val", "p4": p4}

    doc = common.run(args, "S2-P4", [args.freeze, args.manifest, args.dataset, args.pins], compute)
    p4 = doc["p4"]
    print({k: p4[k] for k in ("v3", "b8_raw", "b8_adjusted", "best_tau_percent", "new_class_top1")})


if __name__ == "__main__":
    sys.exit(run_cli(main))
